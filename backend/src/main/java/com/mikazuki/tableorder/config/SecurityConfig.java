package com.mikazuki.tableorder.config;

import java.io.IOException;
import java.time.Clock;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextHolderFilter;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.security.web.savedrequest.NullRequestCache;

import com.mikazuki.tableorder.auth.AdminLoginExpirationFilter;
import com.mikazuki.tableorder.auth.AdminSessionManager;
import com.mikazuki.tableorder.common.ApiResponse;
import com.mikazuki.tableorder.common.ErrorCode;

import jakarta.servlet.http.HttpServletResponse;
import tools.jackson.databind.ObjectMapper;

/**
 * 店舗側の認証・認可と CSRF 対策（技術設計書 8.1）。
 */
@Configuration(proxyBeanMethods = false)
public class SecurityConfig {

	@Bean
	SecurityFilterChain securityFilterChain(HttpSecurity http, CsrfTokenRepository csrfTokenRepository,
			SecurityContextRepository securityContextRepository, Clock clock, ObjectMapper objectMapper)
			throws Exception {
		http
				// SPA 向けの設定。CSRF トークンを毎回 Cookie（XSRF-TOKEN）で渡し、ヘッダー（X-XSRF-TOKEN）で受け取る。
				// 顧客向け API は Cookie を使わないため対象外にする（技術設計書 8.2）
				.csrf(csrf -> csrf.spa()
						.csrfTokenRepository(csrfTokenRepository)
						.ignoringRequestMatchers("/api/customer/**"))
				.securityContext(context -> context.securityContextRepository(securityContextRepository))
				.authorizeHttpRequests(authorize -> authorize
						.requestMatchers(HttpMethod.POST, "/api/admin/auth/login").permitAll()
						.requestMatchers("/api/admin/**").hasRole(AdminSessionManager.ADMIN_ROLE)
						.anyRequest().permitAll())
				.exceptionHandling(exception -> exception
						.authenticationEntryPoint((request, response, e) ->
								writeError(response, objectMapper, ErrorCode.UNAUTHORIZED))
						.accessDeniedHandler((request, response, e) ->
								writeError(response, objectMapper, ErrorCode.FORBIDDEN)))
				.addFilterAfter(new AdminLoginExpirationFilter(clock), SecurityContextHolderFilter.class)
				// ログインは AdminAuthController で行うため、Spring Security 標準の画面と処理は使わない
				.formLogin(AbstractHttpConfigurer::disable)
				.httpBasic(AbstractHttpConfigurer::disable)
				.logout(AbstractHttpConfigurer::disable)
				.requestCache(cache -> cache.requestCache(new NullRequestCache()));
		return http.build();
	}

	@Bean
	CsrfTokenRepository csrfTokenRepository() {
		CookieCsrfTokenRepository repository = CookieCsrfTokenRepository.withHttpOnlyFalse();
		repository.setCookieCustomizer(cookie -> cookie.sameSite("Lax"));
		return repository;
	}

	@Bean
	SecurityContextRepository securityContextRepository() {
		return new HttpSessionSecurityContextRepository();
	}

	@Bean
	PasswordEncoder passwordEncoder() {
		return new BCryptPasswordEncoder();
	}

	private static void writeError(HttpServletResponse response, ObjectMapper objectMapper, ErrorCode errorCode)
			throws IOException {
		response.setStatus(errorCode.getStatus().value());
		response.setContentType(MediaType.APPLICATION_JSON_VALUE);
		response.setCharacterEncoding("UTF-8");
		objectMapper.writeValue(response.getOutputStream(), ApiResponse.error(errorCode));
	}
}
