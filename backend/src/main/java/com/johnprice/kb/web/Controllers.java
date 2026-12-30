package com.johnprice.kb.web;
import com.johnprice.kb.domain.Entities.*;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.johnprice.kb.repository.*;
import com.johnprice.kb.security.Security;
import com.johnprice.kb.security.Security.*;
import com.johnprice.kb.service.*;
import jakarta.validation.constraints.*;
import org.springframework.http.*;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import java.io.IOException;
import java.util.*;

public class Controllers {

  public record LoginReq(@NotBlank String username,@NotBlank String password){}
  public record AskReq(@NotBlank String question,Long kbId){}
  public record KbReq(@NotBlank String name,String description,String ownerDepartment){}
  public record TicketReq(@NotBlank String title,@NotBlank String description,String category,Priority priority){}
  public record TransitionReq(TicketStatus status,String assignee){}
  public record FeedbackReq(Long logId,int feedback){}

  @RestController @RequestMapping("/api/auth")
  public static class Auth {
    private final UserMapper users;private final PasswordEncoder enc;private final JwtService jwt;
    public Auth(UserMapper u,PasswordEncoder e,JwtService j){users=u;enc=e;jwt=j;}
    @PostMapping("/login") public ResponseEntity<?> login(@RequestBody LoginReq r){
      AppUser found=users.selectOne(new LambdaQueryWrapper<AppUser>().eq(AppUser::getUsername,r.username()));
      if(found==null||!found.enabled||!enc.matches(r.password(),found.passwordHash))
        return ResponseEntity.status(401).body(Map.of("error","invalid credentials"));
      AppUser user=found;
      return ResponseEntity.ok(Map.of("token",jwt.issue(user),"username",user.username,
        "role",user.role.name(),"department",user.department,"displayName",user.displayName));
    }
    @GetMapping("/me") public Map<String,Object> me(){
      Principal p=Security.current();
      return Map.of("username",p.username(),"role",p.role().name(),"department",p.department());
    }
  }

  @RestController @RequestMapping("/api/kb")
  public static class Kb {
    private final KbMapper kbs;private final DocMapper docs;private final DocumentService docSvc;
    public Kb(KbMapper k,DocMapper d,DocumentService s){kbs=k;docs=d;docSvc=s;}
    @GetMapping public List<KnowledgeBase> list(){return kbs.selectList(null);}
    @PostMapping public KnowledgeBase create(@RequestBody KbReq r){
      KnowledgeBase kb=new KnowledgeBase();kb.name=r.name();kb.description=r.description();
      kb.ownerDepartment=r.ownerDepartment();kbs.insert(kb);return kb;}
    @GetMapping("/{kbId}/documents") public List<KbDocument> documents(@PathVariable Long kbId){
      Principal p=Security.current();
      return docs.selectList(new LambdaQueryWrapper<KbDocument>().eq(KbDocument::getKbId,kbId).orderByDesc(KbDocument::getId)).stream()
        .filter(d->Security.visible(d.visibleDepartments,d.visibleRoles,p))
        .peek(d->d.rawText=null).toList();}
    @PostMapping("/{kbId}/documents") public KbDocument upload(@PathVariable Long kbId,
        @RequestParam String title,@RequestParam MultipartFile file,
        @RequestParam(required=false)String visibleDepartments,
        @RequestParam(required=false)String visibleRoles) throws IOException{
      KbDocument d=docSvc.ingest(kbId,title,file.getOriginalFilename(),file.getContentType(),
        file.getBytes(),visibleDepartments,visibleRoles);
      docSvc.indexAsync(d.id);d.rawText=null;return d;}
    @PostMapping("/documents/text") public KbDocument createText(@RequestBody Map<String,String> r) throws IOException{
      KbDocument d=docSvc.ingest(Long.valueOf(r.get("kbId")),r.get("title"),
        r.getOrDefault("fileName","doc.md"),"text/markdown",
        r.get("content").getBytes(java.nio.charset.StandardCharsets.UTF_8),
        r.get("visibleDepartments"),r.get("visibleRoles"));
      docSvc.index(d.id);d.rawText=null;return d;}
    @PostMapping("/documents/{id}/reindex") public KbDocument reindex(@PathVariable Long id){
      docSvc.index(id);KbDocument d=docs.selectById(id);d.rawText=null;return d;}
    @PutMapping("/documents/{id}") public KbDocument update(@PathVariable Long id,
        @RequestParam MultipartFile file) throws IOException{
      KbDocument d=docSvc.updateContent(id,file.getBytes(),file.getOriginalFilename());
      docSvc.index(d.id);d.rawText=null;return d;}
    @DeleteMapping("/documents/{id}") public Map<String,Object> delete(@PathVariable Long id){
      docSvc.delete(id);return Map.of("deleted",id);}
  }

  @RestController @RequestMapping("/api/qa")
  public static class Qa {
    private final RagService rag;private final QaLogMapper logs;
    public Qa(RagService r,QaLogMapper l){rag=r;logs=l;}
    @PostMapping("/ask") public ResponseEntity<?> ask(@RequestBody AskReq r){
      if(rag.overCostCap())return ResponseEntity.status(429)
        .body(Map.of("error","monthly AI cost cap reached"));
      return ResponseEntity.ok(rag.ask(r.question(),Security.current(),r.kbId()));}
    @PostMapping("/feedback") public Map<String,Object> feedback(@RequestBody FeedbackReq r){
      QaLog log=logs.selectById(r.logId());
      log.feedback=r.feedback()>0?1:-1;logs.updateById(log);
      return Map.of("ok",true);}
  }

  @RestController @RequestMapping("/api/tickets")
  public static class Tickets {
    private final TicketMapper tickets;private final TicketService svc;
    public Tickets(TicketMapper t,TicketService s){tickets=t;svc=s;}
    @GetMapping public List<Ticket> list(){return tickets.selectList(new LambdaQueryWrapper<Ticket>().orderByDesc(Ticket::getId));}
    @PostMapping public Ticket create(@RequestBody TicketReq r){
      Ticket t=new Ticket();t.title=r.title();t.description=r.description();
      t.category=r.category();if(r.priority()!=null)t.priority=r.priority();
      return svc.create(t,Security.current());}
    @PostMapping("/{id}/assist") public Ticket assist(@PathVariable Long id){
      Ticket t=tickets.selectById(id);
      Ticket done=svc.assist(t,Security.current());tickets.updateById(done);return done;}
    @PostMapping("/{id}/transition") public ResponseEntity<?> transition(@PathVariable Long id,
        @RequestBody TransitionReq r){
      try{return ResponseEntity.ok(svc.transition(id,r.status(),r.assignee()));}
      catch(IllegalStateException e){return ResponseEntity.badRequest().body(Map.of("error",e.getMessage()));}}
  }

  @RestController @RequestMapping("/api/admin")
  public static class Admin {
    private final QaLogMapper logs;private final EvalService eval;private final EvalRunMapper runs;
    private final RagService rag;
    public Admin(QaLogMapper l,EvalService e,EvalRunMapper r,RagService rag){logs=l;eval=e;runs=r;this.rag=rag;}
    @GetMapping("/qa-logs") public List<QaLog> qaLogs(){return logs.selectList(new LambdaQueryWrapper<QaLog>().orderByDesc(QaLog::getId).last("LIMIT 100"));}
    @GetMapping("/stats") public Map<String,Object> stats(){
      var all=logs.selectList(null);
      long refused=all.stream().filter(l->l.refused).count();
      double avgLatency=all.isEmpty()?0:all.stream().mapToLong(l->l.latencyMs).average().orElse(0);
      long helpful=all.stream().filter(l->l.feedback!=null&&l.feedback>0).count();
      long unhelpful=all.stream().filter(l->l.feedback!=null&&l.feedback<0).count();
      return Map.of("totalQuestions",all.size(),"refused",refused,
        "refusalRate",all.isEmpty()?0:(double)refused/all.size(),
        "avgLatencyMs",avgLatency,"monthCostUsd",rag.monthCostUsd(),
        "helpful",helpful,"unhelpful",unhelpful);}
    @PostMapping("/eval/run") public EvalRun runEval(){return eval.runAll();}
    @GetMapping("/eval/runs") public List<EvalRun> evalRuns(){return runs.selectList(new LambdaQueryWrapper<EvalRun>().orderByDesc(EvalRun::getId).last("LIMIT 20"));}
  }
}
