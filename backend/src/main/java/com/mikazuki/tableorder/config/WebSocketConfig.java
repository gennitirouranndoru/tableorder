package com.mikazuki.tableorder.config;

import java.util.List;

import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;
import org.springframework.web.socket.server.support.HttpSessionHandshakeInterceptor;

import com.mikazuki.tableorder.auth.AdminSessionManager;
import com.mikazuki.tableorder.realtime.RealtimeTopics;
import com.mikazuki.tableorder.realtime.SubscriptionAuthorizationInterceptor;

/**
 * STOMP over WebSocket の設定（技術設計書 10 章）。
 * 接続は同一オリジンからだけ受け付ける（Spring の既定）。WebSocket の接続には Cookie が付くため、
 * 他のサイトからの接続を拒否することで CSRF を防ぐ。
 */
@Configuration(proxyBeanMethods = false)
@EnableWebSocketMessageBroker
public class WebSocketConfig implements WebSocketMessageBrokerConfigurer {

	private final SubscriptionAuthorizationInterceptor subscriptionAuthorizationInterceptor;

	public WebSocketConfig(SubscriptionAuthorizationInterceptor subscriptionAuthorizationInterceptor) {
		this.subscriptionAuthorizationInterceptor = subscriptionAuthorizationInterceptor;
	}

	@Override
	public void registerStompEndpoints(StompEndpointRegistry registry) {
		// 購読時にログインの有効期限を判定するため、ログイン日時を WebSocket のセッションにコピーする
		registry.addEndpoint(RealtimeTopics.ENDPOINT)
				.addInterceptors(new HttpSessionHandshakeInterceptor(
						List.of(AdminSessionManager.LOGGED_IN_AT_ATTRIBUTE)));
	}

	@Override
	public void configureMessageBroker(MessageBrokerRegistry registry) {
		registry.enableSimpleBroker(RealtimeTopics.TOPIC_PREFIX);
	}

	@Override
	public void configureClientInboundChannel(ChannelRegistration registration) {
		registration.interceptors(subscriptionAuthorizationInterceptor);
	}
}
