package com.mikazuki.tableorder.stats;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 売上統計（US-27、US-28、US-29）。
 * 集計対象は status = PAID かつ closed_at が期間内の利用セッション。金額は有効数量から求める（技術設計書 7.5）。
 */
@Service
public class StatsService {

	/** 人気商品の件数（US-28） */
	static final int POPULAR_DISH_LIMIT = 10;

	/** 時間帯の数（0〜23 時） */
	static final int HOURS_PER_DAY = 24;

	private final StatsMapper statsMapper;

	public StatsService(StatsMapper statsMapper) {
		this.statsMapper = statsMapper;
	}

	@Transactional(readOnly = true)
	public SalesSummaryResponse getSummary(StatsPeriod period) {
		SalesSummaryRow row = statsMapper.selectSummary(period.startInclusive(), period.endExclusive());
		// 客単価は売上合計 ÷ 客数の切り捨て。客数が 0 のときは 0（US-27）
		long averageSpendPerGuest = row.getGuestTotal() == 0 ? 0 : row.getTotalSales() / row.getGuestTotal();
		return new SalesSummaryResponse(period.from().toString(), period.to().toString(), row.getTotalSales(),
				row.getSessionCount(), row.getGuestTotal(), averageSpendPerGuest);
	}

	@Transactional(readOnly = true)
	public PopularDishesResponse getPopularDishes(StatsPeriod period) {
		List<DishSalesRow> rows = statsMapper.selectDishSales(period.startInclusive(), period.endExclusive());

		// 同数は金額の降順、それでも同じなら商品名の昇順（API 詳細仕様 5.30）。最後に dishId で順序を固定する
		Comparator<DishSalesRow> byAmountThenName = Comparator.comparingLong(DishSalesRow::getAmount).reversed()
				.thenComparing(DishSalesRow::getDishName)
				.thenComparingLong(DishSalesRow::getDishId);
		Comparator<DishSalesRow> byQuantity = Comparator.comparingLong(DishSalesRow::getQuantity).reversed()
				.thenComparing(byAmountThenName);

		return new PopularDishesResponse(rank(rows, byQuantity), rank(rows, byAmountThenName));
	}

	@Transactional(readOnly = true)
	public HourlySalesResponse getHourlySales(StatsPeriod period) {
		Map<Integer, HourlySalesRow> rowsByHour = statsMapper
				.selectHourlySales(period.startInclusive(), period.endExclusive()).stream()
				.collect(Collectors.toMap(HourlySalesRow::getHour, Function.identity()));

		// 売上が無い時間帯も 0 として 24 件返す
		List<HourlySalesResponse.Hour> hours = new ArrayList<>(HOURS_PER_DAY);
		for (int hour = 0; hour < HOURS_PER_DAY; hour++) {
			HourlySalesRow row = rowsByHour.get(hour);
			hours.add(row == null
					? new HourlySalesResponse.Hour(hour, 0, 0)
					: new HourlySalesResponse.Hour(hour, row.getTotalSales(), row.getSessionCount()));
		}
		return new HourlySalesResponse(period.from().toString(), period.to().toString(), hours);
	}

	private static List<PopularDishResponse> rank(List<DishSalesRow> rows, Comparator<DishSalesRow> order) {
		List<DishSalesRow> sorted = rows.stream().sorted(order).limit(POPULAR_DISH_LIMIT).toList();
		List<PopularDishResponse> ranking = new ArrayList<>(sorted.size());
		for (int i = 0; i < sorted.size(); i++) {
			DishSalesRow row = sorted.get(i);
			ranking.add(new PopularDishResponse(i + 1, row.getDishId(), row.getDishName(), row.getQuantity(),
					row.getAmount()));
		}
		return ranking;
	}
}
