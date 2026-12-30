package com.johnprice.kb.security;
import com.johnprice.kb.domain.Entities.*;
import io.jsonwebtoken.*;
import io.jsonwebtoken.security.Keys;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.*;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.*;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import javax.crypto.SecretKey;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;

public class Security {
  public record Principal(String username, Role role, String department) {}

  @Component
  public static class JwtService {
    private final SecretKey key;
    public JwtService(@Value("${app.jwt-secret}")String secret){
      this.key=Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));}
    public String issue(AppUser u){
      return Jwts.builder().subject(u.username)
        .claim("role",u.role.name()).claim("dept",u.department)
        .issuedAt(new Date()).expiration(new Date(System.currentTimeMillis()+12L*3600*1000))
        .signWith(key).compact();}
    public Principal parse(String token){
      Claims c=Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
      return new Principal(c.getSubject(),Role.valueOf(c.get("role",String.class)),c.get("dept",String.class));}
  }

  @Component
  public static class JwtFilter extends OncePerRequestFilter {
    private final JwtService jwt;
    public JwtFilter(JwtService jwt){this.jwt=jwt;}
    protected void doFilterInternal(HttpServletRequest req,HttpServletResponse res,FilterChain chain)
        throws ServletException,IOException{
      String h=req.getHeader("Authorization");
      if(h!=null&&h.startsWith("Bearer ")){
        try{Principal p=jwt.parse(h.substring(7));
          var auth=new UsernamePasswordAuthenticationToken(p,null,
            List.of(new SimpleGrantedAuthority("ROLE_"+p.role().name())));
          SecurityContextHolder.getContext().setAuthentication(auth);
        }catch(Exception ignored){/* invalid token -> stays anonymous, entry point returns 401 */}
      }
      chain.doFilter(req,res);
    }
  }

  @Configuration
  public static class Config {
    @Bean PasswordEncoder passwordEncoder(){return new BCryptPasswordEncoder();}
    @Bean SecurityFilterChain chain(HttpSecurity http,JwtFilter filter) throws Exception{
      return http.csrf(c->c.disable())
        .sessionManagement(s->s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .authorizeHttpRequests(a->a
          .requestMatchers("/api/auth/login","/actuator/health").permitAll()
          .requestMatchers("/api/admin/**").hasAnyRole("ADMIN","MANAGER")
          .anyRequest().authenticated())
        .exceptionHandling(e->e.authenticationEntryPoint((req,res,ex)->{
          res.setStatus(401);res.setContentType("application/json");
          res.getWriter().write("{\"error\":\"unauthorized\"}");}))
        .addFilterBefore(filter,UsernamePasswordAuthenticationFilter.class)
        .build();
    }
  }

  public static Principal current(){
    Authentication a=SecurityContextHolder.getContext().getAuthentication();
    if(a!=null&&a.getPrincipal() instanceof Principal p)return p;
    throw new IllegalStateException("no authenticated principal");
  }

  /** Visibility rule shared by retrieval and listing: empty list = visible to all. */
  public static boolean visible(String depts,String roles,Principal p){
    if(p.role()==Role.ADMIN)return true;
    boolean deptOk=depts==null||depts.isBlank()||
      Arrays.stream(depts.split(",")).map(String::trim).anyMatch(d->d.equalsIgnoreCase(p.department()));
    boolean roleOk=roles==null||roles.isBlank()||
      Arrays.stream(roles.split(",")).map(String::trim).anyMatch(r->r.equalsIgnoreCase(p.role().name()));
    return deptOk&&roleOk;
  }
}
