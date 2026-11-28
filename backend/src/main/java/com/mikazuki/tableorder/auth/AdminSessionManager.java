package com.mikazuki.tableorder.auth;

import java.time.Clock;
import java.util.List;

import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.stereotype.Component;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

/**
 * 管理者のログインセッションを作成・破棄する（技術設計書 8.1）。
 */
@Component
public class AdminSessionManager {

	/** ログイン日時（Instant）を保存するセッション属性。有効期限の判定に使う */
	public static final String LOGGED_IN_AT_ATTRIBUTE = "loggedInAt";
	public static final String ADMIN_ROLE = "ADMIN";
	private static final String ADMIN_PRINCIPAL = "admin";

	private final SecurityContextRepository securityContextRepository;
	private final CsrfTokenRepository csrfTokenRepository;
	private final Clock clock;

	public AdminSessionManager(SecurityContextRepository securityContextRepository,
			CsrfTokenRepository csrfTokenRepository, Clock clock) {
		this.securityContextRepository = securityContextRepository;
		this.csrfTokenRepository = csrfTokenRepository;
		this.clock = clock;
	}

	public void login(HttpServletRequest request, HttpServletResponse response) {
		// セッション固定攻撃を防ぐため、ログイン前のセッションは破棄して作り直す
		invalidateSession(request);
		HttpSession session = request.getSession(true);

		SecurityContext context = SecurityContextHolder.createEmptyContext();
		context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(ADMIN_PRINCIPAL, null,
				List.of(new SimpleGrantedAuthority("ROLE_" + ADMIN_ROLE))));
		SecurityContextHolder.setContext(context);
		securityContextRepository.saveContext(context, request, response);
		session.setAttribute(LOGGED_IN_AT_ATTRIBUTE, clock.instant());

		renewCsrfToken(request, response);
	}

	public void logout(HttpServletRequest request, HttpServletResponse response) {
		invalidateSession(request);
		SecurityContextHolder.clearContext();
		renewCsrfToken(request, response);
	}

	private void invalidateSession(HttpServletRequest request) {
		HttpSession session = request.getSession(false);
		if (session != null) {
			session.invalidate();
		}
	}

	// ログイン状態が変わったら CSRF トークンを作り直す。新しい値は Cookie で返す
	private void renewCsrfToken(HttpServletRequest request, HttpServletResponse response) {
		CsrfToken token = csrfTokenRepository.generateToken(request);
		csrfTokenRepository.saveToken(token, request, response);
	}
}
