package com.mikazuki.tableorder.auth;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.mikazuki.tableorder.common.BusinessException;
import com.mikazuki.tableorder.common.ErrorCode;
import com.mikazuki.tableorder.common.ValidationErrorData;

/**
 * 管理者パスワードの照合とログイン試行制限（US-10、技術設計書 8.1）。
 */
@Service
public class AdminAuthService {

	/** この回数だけ連続で失敗するとロックする */
	static final int MAX_FAILED_LOGIN_COUNT = 5;
	/** 1 回目のロック時間。ロックするたびに 2 倍にする */
	static final Duration INITIAL_LOCK_DURATION = Duration.ofMinutes(15);
	/** ロック時間の上限 */
	static final Duration MAX_LOCK_DURATION = Duration.ofHours(24);
	/** BCrypt が扱えるパスワードの上限（UTF-8 のバイト数） */
	static final int MAX_PASSWORD_BYTES = 72;
	/** 新しいパスワードの文字数の下限（US-11）。文字数はコードポイントで数える */
	static final int MIN_PASSWORD_LENGTH = 8;

	private final AdminAccountMapper adminAccountMapper;
	private final PasswordEncoder passwordEncoder;
	private final Clock clock;

	public AdminAuthService(AdminAccountMapper adminAccountMapper, PasswordEncoder passwordEncoder, Clock clock) {
		this.adminAccountMapper = adminAccountMapper;
		this.passwordEncoder = passwordEncoder;
		this.clock = clock;
	}

	/**
	 * パスワードを照合する。誤りやロック中の場合は BusinessException を投げる。
	 * 失敗回数の更新は例外を投げても残す必要があるため、業務エラーではロールバックしない。
	 */
	@Transactional(noRollbackFor = BusinessException.class)
	public void verifyPassword(String password) {
		verifyPassword("password", password);
	}

	/**
	 * 現在のパスワードを照合してから、新しいパスワードに変更する（US-11）。
	 * 現在のパスワードの誤りはログインの失敗と同じく数え、上限に達するとロックする（API 詳細仕様 5.4）。
	 * 新しいパスワードの検証は照合より先に行い、入力ミスで失敗回数を増やさない。
	 */
	@Transactional(noRollbackFor = BusinessException.class)
	public void changePassword(String currentPassword, String newPassword) {
		if (newPassword.codePointCount(0, newPassword.length()) < MIN_PASSWORD_LENGTH) {
			throw new BusinessException(ErrorCode.VALIDATION_ERROR,
					ValidationErrorData.of("newPassword", MIN_PASSWORD_LENGTH + " 文字以上で入力してください"));
		}
		if (exceedsMaxBytes(newPassword)) {
			throw new BusinessException(ErrorCode.VALIDATION_ERROR,
					ValidationErrorData.of("newPassword", "パスワードが長すぎます"));
		}

		verifyPassword("currentPassword", currentPassword);
		adminAccountMapper.updatePasswordHash(passwordEncoder.encode(newPassword));
	}

	private void verifyPassword(String field, String password) {
		if (exceedsMaxBytes(password)) {
			throw new BusinessException(ErrorCode.VALIDATION_ERROR,
					ValidationErrorData.of(field, "パスワードが長すぎます"));
		}

		AdminAccount account = adminAccountMapper.selectForUpdate();
		// DB の DATETIME は秒までのため、秒未満を切り捨てて比較・保存する
		LocalDateTime now = LocalDateTime.now(clock).truncatedTo(ChronoUnit.SECONDS);

		int failedLoginCount = account.getFailedLoginCount();
		LocalDateTime lockedUntil = account.getLockedUntil();
		int lockCount = account.getLockCount();
		if (lockedUntil != null) {
			if (lockedUntil.isAfter(now)) {
				throw loginLocked(lockedUntil, lockCount);
			}
			// ロック期限を過ぎたら、失敗回数を数え直す。ロック回数は残し、次のロック時間の計算に使う
			failedLoginCount = 0;
		}

		if (passwordEncoder.matches(password, account.getPasswordHash())) {
			if (account.getFailedLoginCount() != 0 || lockedUntil != null || lockCount != 0) {
				adminAccountMapper.updateLoginAttempt(0, null, 0);
			}
			return;
		}

		failedLoginCount++;
		if (failedLoginCount >= MAX_FAILED_LOGIN_COUNT) {
			int newLockCount = lockCount + 1;
			LocalDateTime newLockedUntil = now.plus(lockDuration(newLockCount));
			adminAccountMapper.updateLoginAttempt(failedLoginCount, newLockedUntil, newLockCount);
			throw loginLocked(newLockedUntil, newLockCount);
		}
		adminAccountMapper.updateLoginAttempt(failedLoginCount, null, lockCount);
		throw new BusinessException(ErrorCode.INVALID_PASSWORD);
	}

	private static boolean exceedsMaxBytes(String password) {
		return password.getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES;
	}

	/** n 回目のロック時間。15 分 × 2^(n − 1)、最長 24 時間 */
	static Duration lockDuration(int lockCount) {
		Duration duration = INITIAL_LOCK_DURATION;
		for (int i = 1; i < lockCount && duration.compareTo(MAX_LOCK_DURATION) < 0; i++) {
			duration = duration.multipliedBy(2);
		}
		return duration.compareTo(MAX_LOCK_DURATION) < 0 ? duration : MAX_LOCK_DURATION;
	}

	private BusinessException loginLocked(LocalDateTime lockedUntil, int lockCount) {
		String message = "%d回連続でログインに失敗したため、%sログインできません"
				.formatted(MAX_FAILED_LOGIN_COUNT, formatDuration(lockDuration(lockCount)));
		return new BusinessException(ErrorCode.LOGIN_LOCKED, message,
				new LoginLockedData(lockedUntil.atZone(clock.getZone()).toOffsetDateTime()));
	}

	// 例：15分間、1時間、24時間
	private static String formatDuration(Duration duration) {
		long minutes = duration.toMinutes();
		return minutes < 60 ? minutes + "分間" : duration.toHours() + "時間";
	}
}
