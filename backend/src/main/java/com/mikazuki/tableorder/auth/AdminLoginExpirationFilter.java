package com.mikazuki.tableorder.auth;

import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

/**
 * ログインから一定時間が過ぎたセッションを破棄する（US-10、技術設計書 8.1）。
 * Spring のセッションタイムアウトは無操作時間で判定するため、ログイン日時で別に判定する。
 * Spring Security のフィルターチェーンにだけ登録する（Bean にしない）。
 */
public class AdminLoginExpirationFilter extends OncePerRequestFilter {

	/** ログイン状態の有効期間 */
	public static final Duration LOGIN_VALIDITY = Duration.ofHours(12);

	private final Clock clock;

	public AdminLoginExpirationFilter(Clock clock) {
		this.clock = clock;
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
			throws ServletException, IOException {
		HttpSession session = request.getSession(false);
		if (session != null
				&& session.getAttribute(AdminSessionManager.LOGGED_IN_AT_ATTRIBUTE) instanceof Instant loggedInAt
				&& isExpired(loggedInAt, clock)) {
			session.invalidate();
			SecurityContextHolder.clearContext();
		}
		filterChain.doFilter(request, response);
	}

	/** ログイン日時から有効期間が過ぎているか。WebSocket の購読時の判定にも使う */
	public static boolean isExpired(Instant loggedInAt, Clock clock) {
		return !clock.instant().isBefore(loggedInAt.plus(LOGIN_VALIDITY));
	}
}
