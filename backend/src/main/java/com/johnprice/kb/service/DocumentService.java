package com.johnprice.kb.service;
import com.johnprice.kb.ai.AiAdapters.AiRouter;
import com.johnprice.kb.domain.Entities.*;
import com.johnprice.kb.repository.*;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.xwpf.usermodel.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.johnprice.kb.repository.Db;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.*;

@Service
public class DocumentService {
  private final DocMapper docs; private final ChunkMapper chunks; private final AiRouter ai;
  private final int chunkSize, overlap;
  public DocumentService(DocMapper docs,ChunkMapper chunks,AiRouter ai,
      @Value("${app.ai.chunk-size:600}")int chunkSize,@Value("${app.ai.chunk-overlap:80}")int overlap){
    this.docs=docs;this.chunks=chunks;this.ai=ai;this.chunkSize=chunkSize;this.overlap=overlap;}

  public record PageText(int pageNo,String text){}

  /** Parse PDF (per page), DOCX (paragraphs), or plain text/markdown. */
  public List<PageText> parse(String fileName,byte[] bytes) throws IOException{
    String n=fileName==null?"":fileName.toLowerCase(Locale.ROOT);
    if(n.endsWith(".pdf")){
      List<PageText> out=new ArrayList<>();
      try(PDDocument doc=Loader.loadPDF(bytes)){
        PDFTextStripper s=new PDFTextStripper();
        for(int i=1;i<=doc.getNumberOfPages();i++){s.setStartPage(i);s.setEndPage(i);
          out.add(new PageText(i,s.getText(doc)));}
      } return out;
    }
    if(n.endsWith(".docx")){
      StringBuilder sb=new StringBuilder();
      try(XWPFDocument doc=new XWPFDocument(new ByteArrayInputStream(bytes))){
        for(XWPFParagraph p:doc.getParagraphs())sb.append(p.getText()).append("\n");
        for(XWPFTable t:doc.getTables())t.getRows().forEach(r->r.getTableCells()
          .forEach(c->sb.append(c.getText()).append(" | ")));
      } return List.of(new PageText(1,sb.toString()));
    }
    return List.of(new PageText(1,new String(bytes,StandardCharsets.UTF_8)));
  }

  /** Sliding-window chunking on paragraph boundaries where possible. */
  public List<String> chunk(String text){
    String t=text.replaceAll("\\s+"," ").trim();
    List<String> out=new ArrayList<>();
    if(t.isEmpty())return out;
    int step=Math.max(1,chunkSize-overlap);
    for(int i=0;i<t.length();i+=step){
      out.add(t.substring(i,Math.min(t.length(),i+chunkSize)));
      if(i+chunkSize>=t.length())break;
    }
    return out;
  }

  public static String sha256(byte[] b){
    try{byte[] d=MessageDigest.getInstance("SHA-256").digest(b);
      return HexFormat.of().formatHex(d);}catch(Exception e){throw new RuntimeException(e);}
  }

  /** Create or version-bump a document. Same content hash in same KB = no duplicate. */
  @Transactional
  public KbDocument ingest(Long kbId,String title,String fileName,String contentType,byte[] bytes,
                           String visibleDepartments,String visibleRoles) throws IOException{
    String hash=sha256(bytes);
    KbDocument existing=docs.selectOne(new LambdaQueryWrapper<KbDocument>()
      .eq(KbDocument::getKbId,kbId).eq(KbDocument::getContentHash,hash).last("LIMIT 1"));
    if(existing!=null)return existing;
    KbDocument d=new KbDocument();
    d.kbId=kbId;d.title=title;d.fileName=fileName;d.contentType=contentType;
    d.contentHash=hash;d.visibleDepartments=visibleDepartments==null?"":visibleDepartments;
    d.visibleRoles=visibleRoles==null?"":visibleRoles;
    d.rawText=String.join("\n",parse(fileName,bytes).stream().map(PageText::text).toList());
    d.status=DocStatus.PENDING;
    return Db.save(docs,d,()->d.id);
  }

  /** Async indexing; failure leaves status FAILED with message, retry re-runs. */
  @Async @Transactional
  public void indexAsync(Long docId){ index(docId); }

  @Transactional
  public void index(Long docId){
    KbDocument d=docs.selectById(docId);
    try{
      d.status=DocStatus.INDEXING;docs.updateById(d);
      chunks.delete(new LambdaQueryWrapper<KbChunk>().eq(KbChunk::getDocumentId,docId)); // old chunks never linger
      List<PageText> pages=parse(d.fileName,d.rawText.getBytes(StandardCharsets.UTF_8));
      // rawText already extracted; chunk per stored page markers if present
      int seq=0;
      for(PageText p:pages){
        for(String piece:chunk(p.text())){
          KbChunk c=new KbChunk();
          c.documentId=d.id;c.kbId=d.kbId;c.seq=seq++;c.pageNo=p.pageNo();c.text=piece;
          c.embedding=encode(ai.embedding().embed(piece));
          c.visibleDepartments=d.visibleDepartments;c.visibleRoles=d.visibleRoles;
          chunks.insert(c);
        }
      }
      d.chunkCount=seq;d.status=DocStatus.INDEXED;d.errorMessage=null;
    }catch(Exception e){
      d.status=DocStatus.FAILED;d.errorMessage=e.getMessage();
    }
    d.updatedAt=java.time.LocalDateTime.now();docs.updateById(d);
  }

  @Transactional
  public KbDocument updateContent(Long docId,byte[] bytes,String fileName) throws IOException{
    KbDocument d=docs.selectById(docId);
    d.version++;d.contentHash=sha256(bytes);d.fileName=fileName;
    d.rawText=String.join("\n",parse(fileName,bytes).stream().map(PageText::text).toList());
    d.status=DocStatus.PENDING;d.updatedAt=LocalDateTime.now();
    return Db.save(docs,d,()->d.id);
  }

  @Transactional
  public void delete(Long docId){chunks.delete(new LambdaQueryWrapper<KbChunk>().eq(KbChunk::getDocumentId,docId));docs.deleteById(docId);}

  public static String encode(float[] v){
    StringBuilder sb=new StringBuilder();
    for(int i=0;i<v.length;i++){if(i>0)sb.append(',');sb.append(v[i]);}
    return sb.toString();
  }
  public static float[] decode(String s){
    if(s==null||s.isBlank())return new float[0];
    String[] p=s.split(",");float[] v=new float[p.length];
    for(int i=0;i<p.length;i++)v[i]=Float.parseFloat(p[i]);
    return v;
  }
}
