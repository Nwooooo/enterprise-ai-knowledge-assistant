package com.johnprice.kb;
import com.johnprice.kb.domain.Entities.*;
import com.johnprice.kb.repository.*;
import com.johnprice.kb.security.Security.Principal;
import com.johnprice.kb.service.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import java.nio.charset.StandardCharsets;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
class KbFlowTest {
  @Autowired RagService rag; @Autowired DocumentService docs;
  @Autowired KbMapper kbs; @Autowired DocMapper docMapper; @Autowired ChunkMapper chunks;
  @Autowired TicketService ticketSvc; @Autowired EvalService eval;

  Principal agent=new Principal("agent",Role.AGENT,"SUPPORT");
  Principal sales=new Principal("employee",Role.EMPLOYEE,"SALES");
  Principal hr=new Principal("hr",Role.EMPLOYEE,"HR");

  @Test void answerHasCitations(){
    var a=rag.ask("签收后几天内可以无理由退款？",agent,null);
    assertFalse(a.refused()); assertFalse(a.citations().isEmpty());
    assertTrue(a.answer().contains("退款"));
  }
  @Test void noEvidenceRefuses(){
    var a=rag.ask("公司明年的上市计划是什么？",agent,null);
    assertTrue(a.refused()); assertTrue(a.citations().isEmpty());
  }
  @Test void permissionFilteredAtRetrieval(){
    // HR-only annual-leave doc must not be retrieved by SUPPORT or SALES
    var hits=rag.retrieve("年假入职满5年有几天",agent,null);
    assertTrue(hits.stream().noneMatch(h->h.chunk().text.contains("年假")));
    var hrAnswer=rag.ask("年假入职满5年有几天？",hr,null);
    assertFalse(hrAnswer.refused());
    var salesAnswer=rag.ask("销售经理能批准几折？",sales,null);
    assertFalse(salesAnswer.refused());
    var agentSales=rag.ask("销售经理能批准几折？",agent,null);
    assertTrue(agentSales.citations().stream().noneMatch(c->c.snippet().contains("折扣")));
  }
  @Test void duplicateIngestAndUpdateCleansChunks() throws Exception{
    KnowledgeBase kb=new KnowledgeBase();kb.name="test";kbs.insert(kb);
    byte[] v1="苹果香蕉橙子。".repeat(50).getBytes(StandardCharsets.UTF_8);
    KbDocument d=docs.ingest(kb.id,"水果","a.md","text/markdown",v1,"","");
    docs.index(d.id);
    long before=chunks.selectCount(new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<KbChunk>().eq(KbChunk::getDocumentId,d.id));
    assertTrue(before>0);
    KbDocument dup=docs.ingest(kb.id,"水果","a.md","text/markdown",v1,"","");
    assertEquals(d.id,dup.id); // same hash, no duplicate
    docs.updateContent(d.id,"西瓜葡萄桃子。".getBytes(StandardCharsets.UTF_8),"a.md");
    docs.index(d.id);
    var after=chunks.selectList(new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<KbChunk>().eq(KbChunk::getDocumentId,d.id));
    assertTrue(after.stream().allMatch(c->c.text.contains("西瓜")));
    assertEquals(2,docMapper.selectById(d.id).version);
  }
  @Test void ticketDraftAndStateMachine(){
    Ticket t=new Ticket();t.title="退款咨询";t.description="客户签收后第10天想退款";
    Ticket saved=ticketSvc.create(t,agent);
    assertNotNull(saved.aiDraftReply); assertFalse(saved.aiDraftReply.isBlank());
    Ticket moved=ticketSvc.transition(saved.id,TicketStatus.IN_PROGRESS,"agent");
    assertEquals(TicketStatus.IN_PROGRESS,moved.status);
    assertThrows(IllegalStateException.class,
      ()->ticketSvc.transition(saved.id,TicketStatus.OPEN,null));
  }
  @Test void evalSetRuns(){
    EvalRun run=eval.runAll();
    assertEquals(30,run.total);
    System.out.printf("EVAL citationHitRate=%.3f refusalAccuracy=%.3f avgLatencyMs=%.1f cost=%.4f%n",
      run.citationHitRate,run.refusalAccuracy,run.avgLatencyMs,run.totalCostUsd);
  }
}
