package com.mikazuki.tableorder.auth;

import java.time.LocalDateTime;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface AdminAccountMapper {

	/** 管理者の行をロックして取得する。同時にログインしても失敗回数を正しく数えるため */
	AdminAccount selectForUpdate();

	/** ログイン失敗回数、ロック期限、ロック回数を更新する */
	int updateLoginAttempt(@Param("failedLoginCount") int failedLoginCount,
			@Param("lockedUntil") LocalDateTime lockedUntil, @Param("lockCount") int lockCount);

	/** パスワードのハッシュ値を更新する */
	int updatePasswordHash(@Param("passwordHash") String passwordHash);
}
