package com.mikazuki.tableorder.call;

import java.time.LocalDateTime;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface StaffCallMapper {

	/** 利用セッションで同じ種別の最新の呼び出し日時。無ければ null（再送間隔の判定に使う。US-08） */
	LocalDateTime selectLatestCalledAt(@Param("sessionId") long sessionId,
			@Param("callType") StaffCallType callType);

	/** 呼び出しを登録する。採番した ID を staffCall.id に設定する */
	int insert(StaffCall staffCall);
}
