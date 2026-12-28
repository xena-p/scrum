package edu.tmu.group67.scrum_development.auth.security;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpMethod;
import org.springframework.context.annotation.*;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.*;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.*;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
@RequiredArgsConstructor
public class SecurityConfig {
    
    private final JwtAuthenticationFilter jwtFilter;

@Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
            .cors(Customizer.withDefaults())
            .csrf(AbstractHttpConfigurer::disable)
            .authorizeHttpRequests(auth -> auth
                .requestMatchers("/auth/**", "/error").permitAll()

                // Only the customer representative approves or rejects a sprint
                .requestMatchers(HttpMethod.PUT, "/sprint/*/process").hasRole("REPRESENTATIVE")

                // Customers can submit backlog items; changing them is for the team and the representative
                .requestMatchers(HttpMethod.POST, "/backlog").authenticated()
                .requestMatchers(HttpMethod.PUT, "/backlog/*").hasAnyRole("DEVELOPER", "REPRESENTATIVE")
                .requestMatchers(HttpMethod.DELETE, "/backlog/*").hasAnyRole("DEVELOPER", "REPRESENTATIVE")

                // Everyone signed in can read
                .requestMatchers(HttpMethod.GET, "/**").authenticated()

                // All other writes (sprint planning, sprint backlog, tasks) are developer work
                .anyRequest().hasRole("DEVELOPER")
            )
            .sessionManagement(sess -> sess.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .addFilterBefore(jwtFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }
}
