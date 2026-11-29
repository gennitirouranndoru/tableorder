package com.mikazuki.tableorder.common;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

/**
 * {@link MaxCodePoints} の検証。文字列の長さをコードポイントで数える。
 */
public class MaxCodePointsValidator implements ConstraintValidator<MaxCodePoints, CharSequence> {

	private int max;

	@Override
	public void initialize(MaxCodePoints constraint) {
		max = constraint.value();
	}

	@Override
	public boolean isValid(CharSequence value, ConstraintValidatorContext context) {
		if (value == null) {
			return true;
		}
		return Character.codePointCount(value, 0, value.length()) <= max;
	}
}
