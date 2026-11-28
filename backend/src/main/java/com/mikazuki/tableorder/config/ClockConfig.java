package com.mikazuki.tableorder.config;

import java.time.Clock;
import java.time.ZoneId;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 現在日時の取得元。日時は Asia/Tokyo で扱う。テストでは時刻を差し替える。
 */
@Configuration(proxyBeanMethods = false)
public class ClockConfig {

	public static final ZoneId ZONE_ID = ZoneId.of("Asia/Tokyo");

	@Bean
	Clock clock() {
		return Clock.system(ZONE_ID);
	}
}
