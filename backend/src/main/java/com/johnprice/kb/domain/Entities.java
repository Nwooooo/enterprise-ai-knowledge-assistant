package com.johnprice.kb.domain;
import com.baomidou.mybatisplus.annotation.*;
import java.time.LocalDateTime;
import java.util.*;

public class Entities {
  public enum Role { ADMIN, MANAGER, AGENT, EMPLOYEE }
  public enum DocStatus { PENDING, INDEXING, INDEXED, FAILED }
  public enum TicketStatus { OPEN, IN_PROGRESS, WAITING, RESOLVED, CLOSED }
  public enum Priority { LOW, MEDIUM, HIGH, URGENT }

  @TableName("app_user")
  public static class AppUser {
    @TableId(type=IdType.AUTO) public Long id;
    public Long getId(){return id;}
    public String username;
    public String getUsername(){return username;}
    public String passwordHash;
    public String getPasswordHash(){return passwordHash;}
    public String displayName;
    public String getDisplayName(){return displayName;}
    public Role role;
    public Role getRole(){return role;}
    public String department; // e.g. SUPPORT, SALES, HR, OPS
    public String getDepartment(){return department;}
    public boolean enabled = true;
    public boolean getEnabled(){return enabled;}
  }

  @TableName("knowledge_base")
  public static class KnowledgeBase {
    @TableId(type=IdType.AUTO) public Long id;
    public Long getId(){return id;}
    public String name; public String description;
    public String ownerDepartment;
    public String getOwnerDepartment(){return ownerDepartment;}
    public LocalDateTime createdAt = LocalDateTime.now();
    public LocalDateTime getCreatedAt(){return createdAt;}
  }

  @TableName("kb_document")
  public static class KbDocument {
    @TableId(type=IdType.AUTO) public Long id;
    public Long getId(){return id;}
    public Long kbId;
    public Long getKbId(){return kbId;} public String title; public String fileName; public String contentType;
    public int version = 1;
    public int getVersion(){return version;}
    public DocStatus status = DocStatus.PENDING;
    public DocStatus getStatus(){return status;}
    public String errorMessage;
    public String getErrorMessage(){return errorMessage;}
    /** Comma-separated departments allowed; empty = all departments. */
    public String visibleDepartments = "";
    public String getVisibleDepartments(){return visibleDepartments;}
    /** Comma-separated roles allowed; empty = all roles. */
    public String visibleRoles = "";
    public String getVisibleRoles(){return visibleRoles;}
    public String rawText;
    public String getRawText(){return rawText;}
    public String contentHash;
    public String getContentHash(){return contentHash;}
    public int chunkCount;
    public int getChunkCount(){return chunkCount;}
    public LocalDateTime createdAt = LocalDateTime.now();
    public LocalDateTime getCreatedAt(){return createdAt;}
    public LocalDateTime updatedAt = LocalDateTime.now();
    public LocalDateTime getUpdatedAt(){return updatedAt;}
  }

  @TableName("kb_chunk")
  public static class KbChunk {
    @TableId(type=IdType.AUTO) public Long id;
    public Long getId(){return id;}
    public Long documentId;
    public Long getDocumentId(){return documentId;} public Long kbId;
    public Long getKbId(){return kbId;}
    public int seq; public int pageNo;
    public String text;
    public String getText(){return text;}
    /** Embedding stored as comma-separated floats. In the postgres profile the
     *  same values are mirrored into a pgvector column by migration V2 (see docs/adr/0002). */
    public String embedding;
    public String getEmbedding(){return embedding;}
    public String visibleDepartments = "";
    public String getVisibleDepartments(){return visibleDepartments;}
    public String visibleRoles = "";
    public String getVisibleRoles(){return visibleRoles;}
  }

  @TableName("ticket")
  public static class Ticket {
    @TableId(type=IdType.AUTO) public Long id;
    public Long getId(){return id;}
    public String title;
    public String getTitle(){return title;}
    public String description;
    public String getDescription(){return description;}
    public TicketStatus status = TicketStatus.OPEN;
    public TicketStatus getStatus(){return status;}
    public Priority priority = Priority.MEDIUM;
    public Priority getPriority(){return priority;}
    public String category; public String requester; public String assignee;
    public String department;
    public String getDepartment(){return department;}
    public String aiSuggestion;
    public String getAiSuggestion(){return aiSuggestion;}
    public String aiDraftReply;
    public String getAiDraftReply(){return aiDraftReply;}
    public String aiCitations; // JSON array of chunk ids
    public String getAiCitations(){return aiCitations;}
    public LocalDateTime createdAt = LocalDateTime.now();
    public LocalDateTime getCreatedAt(){return createdAt;}
    public LocalDateTime updatedAt = LocalDateTime.now();
    public LocalDateTime getUpdatedAt(){return updatedAt;}
  }

  @TableName("qa_log")
  public static class QaLog {
    @TableId(type=IdType.AUTO) public Long id;
    public Long getId(){return id;}
    public String username; public String department;
    public String question;
    public String getQuestion(){return question;}
    public String answer;
    public String getAnswer(){return answer;}
    public boolean refused;
    public boolean getRefused(){return refused;}
    public String citationChunkIds;
    public String getCitationChunkIds(){return citationChunkIds;}
    public double topScore;
    public double getTopScore(){return topScore;}
    public long latencyMs;
    public long getLatencyMs(){return latencyMs;}
    public int inputTokens; public int outputTokens;
    public double costUsd;
    public double getCostUsd(){return costUsd;}
    public String provider; public String model;
    public Integer feedback; // 1 helpful, -1 not helpful, null none
    public Integer getFeedback(){return feedback;}
    public LocalDateTime createdAt = LocalDateTime.now();
    public LocalDateTime getCreatedAt(){return createdAt;}
  }

  @TableName("eval_question")
  public static class EvalQuestion {
    @TableId(type=IdType.AUTO) public Long id;
    public Long getId(){return id;}
    public String question;
    public String getQuestion(){return question;}
    /** Substring expected in a cited chunk title/text; empty means refusal expected. */
    public String expectedKeyword;
    public String getExpectedKeyword(){return expectedKeyword;}
    public boolean expectRefusal;
    public boolean getExpectRefusal(){return expectRefusal;}
    public String asDepartment;
    public String getAsDepartment(){return asDepartment;}
    public Role asRole = Role.EMPLOYEE;
    public Role getAsRole(){return asRole;}
  }

  @TableName("eval_run")
  public static class EvalRun {
    @TableId(type=IdType.AUTO) public Long id;
    public Long getId(){return id;}
    public int total; public int citationHits; public int correctRefusals;
    public double citationHitRate; public double refusalAccuracy;
    public double avgLatencyMs; public double totalCostUsd;
    public String detailJson;
    public String getDetailJson(){return detailJson;}
    public LocalDateTime createdAt = LocalDateTime.now();
    public LocalDateTime getCreatedAt(){return createdAt;}
  }
}
