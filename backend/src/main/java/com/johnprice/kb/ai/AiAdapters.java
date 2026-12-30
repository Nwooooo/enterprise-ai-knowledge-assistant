package com.johnprice.kb.ai;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.regex.*;

/** Embedding + chat provider abstraction. Default "mock" provider is fully
 *  deterministic and offline so the demo runs with zero API keys.
 *  Set AI_PROVIDER=openai-compatible and AI_API_KEY to use a real model. */
public class AiAdapters {

  public interface EmbeddingProvider { float[] embed(String text); String name(); }
  public interface ChatProvider {
    record Result(String text,int inputTokens,int outputTokens,String model){}
    Result complete(String systemPrompt,String userPrompt);
    String name();
  }

  /** Deterministic hashing embedding over character n-grams + word tokens.
   *  Not a semantic model: it gives stable lexical similarity for demos/tests. */
  @Component
  public static class MockEmbedding implements EmbeddingProvider {
    private final int dim;
    public MockEmbedding(@Value("${app.ai.embedding-dim:256}") int dim){this.dim=dim;}
    public String name(){return "mock-hashing";}
    public float[] embed(String text){
      float[] v=new float[dim];
      String t=text==null?"":text.toLowerCase(Locale.ROOT);
      List<String> toks=new ArrayList<>();
      Matcher m=Pattern.compile("[\\p{L}\\p{N}]+").matcher(t);
      while(m.find()){String w=m.group();toks.add(w);
        for(int i=0;i+1<w.length();i++) toks.add(w.substring(i,i+2));}
      for(String tok:toks){int h=hash(tok);v[Math.floorMod(h,dim)]+= (h%2==0?1f:-1f);}
      double n=0;for(float x:v)n+=x*x;n=Math.sqrt(n);
      if(n>0)for(int i=0;i<dim;i++)v[i]/=n;
      return v;
    }
    private int hash(String s){try{byte[] d=MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8));
      return ((d[0]&0xff)<<24)|((d[1]&0xff)<<16)|((d[2]&0xff)<<8)|(d[3]&0xff);}catch(Exception e){return s.hashCode();}}
  }

  /** Extractive mock chat: composes an answer only from the supplied context
   *  block (the service passes cited chunks), never inventing facts. */
  @Component
  public static class MockChat implements ChatProvider {
    public String name(){return "mock-extractive";}
    public Result complete(String system,String user){
      String ctx=user;
      int i=user.indexOf("CONTEXT:\\n"); if(i>=0)ctx=user.substring(i+9);
      int j=ctx.indexOf("\\nQUESTION:"); if(j>=0)ctx=ctx.substring(0,j);
      StringBuilder sb=new StringBuilder();
      for(String line:ctx.split("\\n")){String s=line.trim();
        if(s.startsWith("[")) sb.append(s).append("\n");}
      String text=sb.length()==0?"根据现有知识库无法回答该问题。":sb.toString().trim();
      return new Result(text,estimate(user),estimate(text),"mock-extractive");
    }
    static int estimate(String s){return Math.max(1,(s==null?0:s.length())/2);}
  }

  @Component
  public static class OpenAiCompatible implements EmbeddingProvider, ChatProvider {
    private final String baseUrl,apiKey,chatModel,embModel; private final int dim;
    private final RestClient http=RestClient.create();
    public OpenAiCompatible(@Value("${app.ai.base-url}")String b,@Value("${app.ai.api-key:}")String k,
      @Value("${app.ai.chat-model}")String cm,@Value("${app.ai.embedding-model}")String em,
      @Value("${app.ai.embedding-dim:256}")int dim){baseUrl=b;apiKey=k;chatModel=cm;embModel=em;this.dim=dim;}
    public String name(){return "openai-compatible";}
    public float[] embed(String text){
      Map<?,?> r=http.post().uri(baseUrl+"/embeddings").header("Authorization","Bearer "+apiKey)
        .body(Map.of("model",embModel,"input",text)).retrieve().body(Map.class);
      List<?> data=(List<?>)r.get("data"); List<?> emb=(List<?>)((Map<?,?>)data.get(0)).get("embedding");
      float[] v=new float[Math.min(dim,emb.size())];
      for(int i=0;i<v.length;i++)v[i]=((Number)emb.get(i)).floatValue();
      return v;
    }
    public Result complete(String system,String user){
      Map<?,?> r=http.post().uri(baseUrl+"/chat/completions").header("Authorization","Bearer "+apiKey)
        .body(Map.of("model",chatModel,"temperature",0.2,"messages",List.of(
          Map.of("role","system","content",system),Map.of("role","user","content",user))))
        .retrieve().body(Map.class);
      Map<?,?> choice=(Map<?,?>)((List<?>)r.get("choices")).get(0);
      String text=String.valueOf(((Map<?,?>)choice.get("message")).get("content"));
      Object uo=r.get("usage");Map<?,?> usage=uo instanceof Map<?,?> mm?mm:Map.of();
      return new Result(text,num(usage.get("prompt_tokens")),num(usage.get("completion_tokens")),chatModel);
    }
    private int num(Object o){return o instanceof Number n?n.intValue():0;}
  }

  /** Selects the active provider pair from configuration, with mock fallback
   *  when no API key is configured (documented degradation, ADR-0003). */
  @Component
  public static class AiRouter {
    private final EmbeddingProvider embedding; private final ChatProvider chat;
    public final boolean usingMock;
    public AiRouter(MockEmbedding me,MockChat mc,OpenAiCompatible real,
        @Value("${app.ai.provider:mock}")String provider,@Value("${app.ai.api-key:}")String key){
      boolean realWanted="openai-compatible".equalsIgnoreCase(provider)&&key!=null&&!key.isBlank();
      this.embedding=realWanted?real:me; this.chat=realWanted?real:mc; this.usingMock=!realWanted;
    }
    public EmbeddingProvider embedding(){return embedding;}
    public ChatProvider chat(){return chat;}
  }
}
