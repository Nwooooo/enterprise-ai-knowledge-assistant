package com.johnprice.kb.service;
import com.johnprice.kb.ai.AiAdapters.*;
import com.johnprice.kb.domain.Entities.*;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.johnprice.kb.repository.*;
import com.johnprice.kb.security.Security;
import com.johnprice.kb.security.Security.Principal;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class RagService {
  private final ChunkMapper chunks; private final DocMapper docs; private final QaLogMapper logs;
  private final AiRouter ai; private final double threshold; private final int topK;
  private final double priceIn,priceOut,monthlyCap;
  public RagService(ChunkMapper chunks,DocMapper docs,QaLogMapper logs,AiRouter ai,
      @Value("${app.ai.refusal-threshold:0.18}")double threshold,@Value("${app.ai.top-k:5}")int topK,
      @Value("${app.ai.price-per-1k-input-usd:0.00015}")double priceIn,
      @Value("${app.ai.price-per-1k-output-usd:0.0006}")double priceOut,
      @Value("${app.ai.monthly-cost-cap-usd:50}")double monthlyCap){
    this.chunks=chunks;this.docs=docs;this.logs=logs;this.ai=ai;this.threshold=threshold;
    this.topK=topK;this.priceIn=priceIn;this.priceOut=priceOut;this.monthlyCap=monthlyCap;}

  public record Citation(Long chunkId,Long documentId,String documentTitle,int pageNo,double score,String snippet){}
  public record Answer(String answer,boolean refused,List<Citation> citations,double topScore,
                       long latencyMs,int inputTokens,int outputTokens,double costUsd,String provider){}
  public record Scored(KbChunk chunk,double score){}

  /** Retrieval with permission filtering BEFORE ranking: restricted chunks are
   *  never scored, never cited, never sent to the model (ADR-0001). */
  public List<Scored> retrieve(String query,Principal p,Long kbId){
    float[] q=ai.embedding().embed(query);
    List<KbChunk> pool=chunks.selectList(kbId==null?null:new LambdaQueryWrapper<KbChunk>().eq(KbChunk::getKbId,kbId));
    return pool.stream()
      .filter(c->Security.visible(c.visibleDepartments,c.visibleRoles,p))
      .map(c->new Scored(c,cosine(q,DocumentService.decode(c.embedding))))
      .sorted(Comparator.comparingDouble(Scored::score).reversed())
      .limit(topK).toList();
  }

  public Answer ask(String question,Principal p,Long kbId){
    long t0=System.currentTimeMillis();
    List<Scored> hits=retrieve(question,p,kbId);
    double top=hits.isEmpty()?0:hits.get(0).score();
    Answer ans;
    if(hits.isEmpty()||top<threshold){
      ans=new Answer("根据现有知识库无法回答该问题：未检索到足够依据。建议补充相关文档或转人工处理。",
        true,List.of(),top,0,0,0,0,ai.chat().name());
    }else{
      StringBuilder ctx=new StringBuilder();
      List<Citation> cites=new ArrayList<>();
      for(Scored s:hits){
        KbDocument src=docs.selectById(s.chunk().documentId);String title=src==null?"?":src.title;
        ctx.append("[").append(title).append(" p.").append(s.chunk().pageNo).append("] ")
           .append(s.chunk().text).append("\n");
        cites.add(new Citation(s.chunk().id,s.chunk().documentId,title,s.chunk().pageNo,
          round(s.score()),snippet(s.chunk().text)));
      }
      String system="你是企业知识库助手。只能依据 CONTEXT 回答，逐条标注来源 [文档名 p.页码]；"
        +"CONTEXT 不足以回答时明确说无法回答，不要编造。";
      String user="CONTEXT:\n"+ctx+"\nQUESTION: "+question;
      ChatProvider.Result r=ai.chat().complete(system,user);
      double cost=ai.usingMock?0:r.inputTokens()/1000.0*priceIn+r.outputTokens()/1000.0*priceOut;
      ans=new Answer(r.text(),false,cites,top,0,r.inputTokens(),r.outputTokens(),cost,ai.chat().name());
    }
    long latency=System.currentTimeMillis()-t0;
    QaLog log=new QaLog();
    log.username=p.username();log.department=p.department();log.question=question;
    log.answer=ans.answer();log.refused=ans.refused();log.topScore=ans.topScore();
    log.citationChunkIds=ans.citations().stream().map(c->String.valueOf(c.chunkId()))
      .collect(Collectors.joining(","));
    log.latencyMs=latency;log.inputTokens=ans.inputTokens();log.outputTokens=ans.outputTokens();
    log.costUsd=ans.costUsd();log.provider=ans.provider();log.model=ans.provider();
    logs.insert(log);
    return new Answer(ans.answer(),ans.refused(),ans.citations(),ans.topScore(),latency,
      ans.inputTokens(),ans.outputTokens(),ans.costUsd(),ans.provider());
  }

  public double monthCostUsd(){
    var from=java.time.LocalDateTime.now().minusDays(30);
    return logs.selectList(null).stream().filter(l->l.createdAt!=null&&l.createdAt.isAfter(from))
      .mapToDouble(l->l.costUsd).sum();
  }
  public boolean overCostCap(){return monthCostUsd()>=monthlyCap;}

  static double cosine(float[] a,float[] b){
    int n=Math.min(a.length,b.length);double dot=0,na=0,nb=0;
    for(int i=0;i<n;i++){dot+=a[i]*b[i];na+=a[i]*a[i];nb+=b[i]*b[i];}
    return (na==0||nb==0)?0:dot/(Math.sqrt(na)*Math.sqrt(nb));
  }
  private static double round(double v){return Math.round(v*1000)/1000.0;}
  private static String snippet(String t){return t.length()<=220?t:t.substring(0,220)+"…";}
}
