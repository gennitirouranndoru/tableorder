package com.mikazuki.tableorder.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import com.mikazuki.tableorder.storage.LocalImageStorage;

/**
 * ローカルに保存した商品画像を /images/** で配信する（技術設計書 3.2）。
 * 本番で S3 に切り替えたら、CloudFront が /images/* を配信する（技術設計書 3.1）。
 */
@Configuration(proxyBeanMethods = false)
public class WebMvcConfig implements WebMvcConfigurer {

	private final LocalImageStorage localImageStorage;

	public WebMvcConfig(LocalImageStorage localImageStorage) {
		this.localImageStorage = localImageStorage;
	}

	@Override
	public void addResourceHandlers(ResourceHandlerRegistry registry) {
		// 末尾の / が無いとディレクトリとして扱われない
		String location = localImageStorage.getRootDirectory().toUri().toString();
		registry.addResourceHandler(LocalImageStorage.URL_PREFIX + "**")
				.addResourceLocations(location.endsWith("/") ? location : location + "/");
	}
}
