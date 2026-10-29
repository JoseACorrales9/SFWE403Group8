package edu.arizona.gdas;
import org.springframework.context.annotation.*;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.authentication.*;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import java.util.List;
@Configuration
public class SecurityConfig {
 @Bean PasswordEncoder encoder(){return new BCryptPasswordEncoder();}
 @Bean SecurityFilterChain chain(HttpSecurity http, AdmissionsService service) throws Exception {
  http.authenticationProvider(new AuthenticationProvider(){
   public Authentication authenticate(Authentication a) throws AuthenticationException {
    var u=service.authenticate(a.getName(),a.getCredentials().toString());
    Object principal=u.containsKey("invitation_version")?new InvitationPrincipal((String)u.get("username"),(String)u.get("invitation_version")):u.get("username");
    return new UsernamePasswordAuthenticationToken(principal,null,List.of(new SimpleGrantedAuthority("ROLE_"+u.get("role"))));
   }
   public boolean supports(Class<?> c){return UsernamePasswordAuthenticationToken.class.isAssignableFrom(c);}
  });
  http.authorizeHttpRequests(a->a.requestMatchers("/","/index.html","/app.js","/style.css","/api/csrf","/api/register","/api/recover","/error").permitAll().anyRequest().authenticated())
   .formLogin(f->f.loginProcessingUrl("/login").successHandler((q,r,a)->r.setStatus(204)).failureHandler((q,r,e)->r.sendError(401,"Login unavailable")))
   .logout(l->l.logoutUrl("/logout").logoutSuccessHandler((q,r,a)->r.setStatus(204)))
   .exceptionHandling(e->e.authenticationEntryPoint((q,r,x)->r.sendError(401)))
   .headers(h->h.contentSecurityPolicy(c->c.policyDirectives("default-src 'self'; script-src 'self'; style-src 'self'; frame-ancestors 'none'; base-uri 'self'; form-action 'self'")));
  return http.build();
 }
}
