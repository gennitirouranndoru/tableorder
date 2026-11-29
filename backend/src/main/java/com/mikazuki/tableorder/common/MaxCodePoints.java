package com.mikazuki.tableorder.common;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

/**
 * 文字数の上限。Unicode の文字（コードポイント）で数え、絵文字などのサロゲートペアも 1 文字とする
 * （API 詳細仕様 1.2）。DB の VARCHAR の文字数と一致させるため、{@code @Size} の代わりに使う。
 * null は検証しない（必須かどうかは {@code @NotBlank} などで検証する）。
 */
@Documented
@Constraint(validatedBy = MaxCodePointsValidator.class)
@Target({ ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT })
@Retention(RetentionPolicy.RUNTIME)
public @interface MaxCodePoints {

	int value();

	String message();

	Class<?>[] groups() default {};

	Class<? extends Payload>[] payload() default {};
}
