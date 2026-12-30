package com.johnprice.kb.service;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.johnprice.kb.domain.Entities.*;
import com.johnprice.kb.repository.*;
import com.johnprice.kb.security.Security.Principal;
import org.springframework.stereotype.Service;
import java.util.*;

/** Fixed evaluation set runner: citation hit = expected keyword appears in a
 *  cited snippet; refusal accuracy = expected refusals actually refused. */
@Service
public class EvalService {
  private final EvalQuestionMapper questions; private final EvalRunMapper runs; private final RagService rag;
  public EvalService(EvalQuestionMapper q,EvalRunMapper r,RagService rag){questions=q;runs=r;this.rag=rag;}

  public EvalRun runAll(){
    List<EvalQuestion> qs=questions.selectList(null);
    int hits=0,hitDenom=0,refOk=0,refDenom=0;double latency=0,cost=0;
    List<Map<String,Object>> detail=new ArrayList<>();
    for(EvalQuestion q:qs){
      Principal p=new Principal("eval",q.asRole,q.asDepartment);
      RagService.Answer a=rag.ask(q.question,p,null);
      latency+=a.latencyMs();cost+=a.costUsd();
      boolean pass;
      if(q.expectRefusal){refDenom++;pass=a.refused();if(pass)refOk++;}
      else{hitDenom++;
        pass=!a.refused()&&a.citations().stream()
          .anyMatch(c->c.snippet().contains(q.expectedKeyword)||c.documentTitle().contains(q.expectedKeyword));
        if(pass)hits++;}
      detail.add(Map.of("question",q.question,"expectRefusal",q.expectRefusal,
        "refused",a.refused(),"pass",pass,"topScore",a.topScore()));
    }
    EvalRun run=new EvalRun();
    run.total=qs.size();run.citationHits=hits;run.correctRefusals=refOk;
    run.citationHitRate=hitDenom==0?0:(double)hits/hitDenom;
    run.refusalAccuracy=refDenom==0?0:(double)refOk/refDenom;
    run.avgLatencyMs=qs.isEmpty()?0:latency/qs.size();run.totalCostUsd=cost;
    try{run.detailJson=new ObjectMapper().writeValueAsString(detail);}catch(Exception e){run.detailJson="[]";}
    runs.insert(run);return run;
  }
}
