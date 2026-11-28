package com.mikazuki.tableorder.common;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * 内消費税額の計算（US-16 受け入れ条件 1：floor(税込合計 × 10 ÷ 110)）。
 */
class TaxCalculatorTest {

	@ParameterizedTest(name = "税込合計 {0} 円の内消費税額は {1} 円")
	@CsvSource({
			"0, 0",
			"1, 0",
			"10, 0",
			"11, 1",
			"109, 9",
			"110, 10",
			"980, 89",
			"1000, 90",
			"2720, 247",
			"999999, 90909",
	})
	void 税込合計から内消費税額を切り捨てで逆算する(int totalAmount, int expected) {
		assertThat(TaxCalculator.taxAmount(totalAmount)).isEqualTo(expected);
	}
}
