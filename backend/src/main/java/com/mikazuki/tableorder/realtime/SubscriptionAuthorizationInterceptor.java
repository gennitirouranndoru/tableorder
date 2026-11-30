package com.mikazuki.tableorder.realtime;

import java.security.Principal;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;

import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessageDeliveryException;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

import com.mikazuki.tableorder.auth.AdminLoginExpirationFilter;
import com.mikazuki.tableorder.auth.AdminSessionManager;
import com.mikazuki.tableorder.session.TableSessionMapper;

/**
 * 購読時の権限チェック（技術設計書 10.2）。許可しない購読は拒否し、接続を切る。
 * 店舗向けトピックはログイン済み、セッション向けトピックはセッショントークンが存在することを確かめる。
 */
@Component
public class SubscriptionAuthorizationInterceptor implements ChannelInterceptor {

	private static final String ADMIN_AUTHORITY = "ROLE_" + AdminSessionManager.ADMIN_ROLE;

	private final Clock clock;
	private final TableSessionMapper tableSessionMapper;

	public SubscriptionAuthorizationInterceptor(Clock clock, TableSessionMapper tableSessionMapper) {
		this.clock = clock;
		this.tableSessionMapper = tableSessionMapper;
	}

	@Override
	public Message<?> preSend(Message<?> message, MessageChannel channel) {
		StompHeaderAccessor accessor = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
		if (accessor == null) {
			return message;
		}
		// サーバーからの通知専用のため、クライアントからの送信は受け付けない（技術設計書 10.1）
		if (StompCommand.SEND.equals(accessor.getCommand())) {
			throw new MessageDeliveryException("送信は受け付けていません");
		}
		if (StompCommand.SUBSCRIBE.equals(accessor.getCommand())) {
			String destination = accessor.getDestination();
			if (RealtimeTopics.ADMIN.equals(destination)) {
				if (!isLoggedInAdmin(accessor.getUser(), accessor.getSessionAttributes())) {
					throw new MessageDeliveryException("ログインしてください");
				}
			} else if (destination != null && destination.startsWith(RealtimeTopics.SESSION_PREFIX)) {
				// セッション向けトピックは、セッショントークンが存在すれば購読できる
				String sessionToken = destination.substring(RealtimeTopics.SESSION_PREFIX.length());
				if (sessionToken.isEmpty() || tableSessionMapper.selectByToken(sessionToken) == null) {
					throw new MessageDeliveryException("このトピックは購読できません");
				}
			} else {
				throw new MessageDeliveryException("このトピックは購読できません");
			}
		}
		return message;
	}

	// 接続時の HTTP セッションがログイン済みで、ログインの有効期限内であること
	private boolean isLoggedInAdmin(Principal user, Map<String, Object> sessionAttributes) {
		if (!(user instanceof Authentication authentication) || !authentication.isAuthenticated()) {
			return false;
		}
		boolean admin = authentication.getAuthorities().stream()
				.anyMatch(authority -> ADMIN_AUTHORITY.equals(authority.getAuthority()));
		if (!admin || sessionAttributes == null) {
			return false;
		}
		return sessionAttributes.get(AdminSessionManager.LOGGED_IN_AT_ATTRIBUTE) instanceof Instant loggedInAt
				&& !AdminLoginExpirationFilter.isExpired(loggedInAt, clock);
	}
}
