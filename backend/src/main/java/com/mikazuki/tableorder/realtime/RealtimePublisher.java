package com.mikazuki.tableorder.realtime;

import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * WebSocket の配信。Service から呼び出す（技術設計書 5.2）。
 * トランザクションの中で呼ばれた場合はコミット後に送り、ロールバックした変更を通知しないようにする。
 */
@Component
public class RealtimePublisher {

	private final SimpMessagingTemplate messagingTemplate;

	public RealtimePublisher(SimpMessagingTemplate messagingTemplate) {
		this.messagingTemplate = messagingTemplate;
	}

	/** 店舗向けトピックに送る */
	public void sendToAdmin(RealtimeMessageType type, Object data) {
		send(RealtimeTopics.ADMIN, new RealtimeMessage(type, data));
	}

	/** セッション向けトピック（同じ利用セッションの顧客端末）に送る */
	public void sendToSession(String sessionToken, RealtimeMessageType type, Object data) {
		send(RealtimeTopics.SESSION_PREFIX + sessionToken, new RealtimeMessage(type, data));
	}

	private void send(String destination, RealtimeMessage message) {
		if (TransactionSynchronizationManager.isSynchronizationActive()) {
			TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
				@Override
				public void afterCommit() {
					messagingTemplate.convertAndSend(destination, message);
				}
			});
		} else {
			messagingTemplate.convertAndSend(destination, message);
		}
	}
}
