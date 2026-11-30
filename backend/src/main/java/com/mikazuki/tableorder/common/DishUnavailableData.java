package com.mikazuki.tableorder.common;

import java.util.List;

/**
 * DISH_UNAVAILABLE の data（API 詳細仕様 1.3）。カートへの追加と注文確定で使う。
 */
public record DishUnavailableData(List<Dish> dishes) {

	public record Dish(long dishId, String dishName, boolean soldOut, boolean visible, boolean deleted) {
	}

	public static DishUnavailableData of(Dish dish) {
		return new DishUnavailableData(List.of(dish));
	}
}
