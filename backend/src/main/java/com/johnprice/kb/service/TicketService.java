package com.johnprice.kb.service;
import com.johnprice.kb.domain.Entities.*;
import com.johnprice.kb.repository.TicketMapper;
import com.johnprice.kb.security.Security.Principal;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.johnprice.kb.repository.Db;
import java.util.stream.Collectors;

/** Ticket assistant: AI only drafts. Sending/closing always needs a human. */
@Service
public class TicketService {
  private final TicketMapper tickets; private final RagService rag;
  public TicketService(TicketMapper tickets,RagService rag){this.tickets=tickets;this.rag=rag;}

  @Transactional
  public Ticket create(Ticket t,Principal p){
    t.requester=p.username();t.department=p.department();
    t.status=TicketStatus.OPEN;
    tickets.insert(t);Ticket saved=t;
    assist(saved,p);
    tickets.updateById(saved);return saved;
  }

  /** Retrieve knowledge under the agent's permissions and draft a reply. */
  @Transactional
  public Ticket assist(Ticket t,Principal p){
    RagService.Answer a=rag.ask(t.title+"。"+t.description,p,null);
    if(a.refused()){
      t.aiSuggestion="知识库未检索到足够依据，建议人工核实后处理。";
      t.aiDraftReply="您好，问题已收到，我们正在核实，稍后给您确切答复。";
      t.aiCitations="";
    }else{
      t.aiSuggestion=a.answer();
      t.aiDraftReply="您好，关于您的问题：\n"+a.answer()+"\n如仍未解决，请补充截图或报错信息，我们继续跟进。";
      t.aiCitations=a.citations().stream().map(c->String.valueOf(c.chunkId()))
        .collect(Collectors.joining(","));
    }
    t.updatedAt=java.time.LocalDateTime.now();
    return t;
  }

  @Transactional
  public Ticket transition(Long id,TicketStatus next,String assignee){
    Ticket t=tickets.selectById(id);
    boolean ok=switch(t.status){
      case OPEN -> next==TicketStatus.IN_PROGRESS||next==TicketStatus.CLOSED;
      case IN_PROGRESS -> next==TicketStatus.WAITING||next==TicketStatus.RESOLVED||next==TicketStatus.CLOSED;
      case WAITING -> next==TicketStatus.IN_PROGRESS||next==TicketStatus.RESOLVED;
      case RESOLVED -> next==TicketStatus.CLOSED||next==TicketStatus.IN_PROGRESS;
      case CLOSED -> false;
    };
    if(!ok)throw new IllegalStateException("illegal ticket transition "+t.status+" -> "+next);
    t.status=next;if(assignee!=null)t.assignee=assignee;t.updatedAt=java.time.LocalDateTime.now();
    tickets.updateById(t);return t;
  }
}
