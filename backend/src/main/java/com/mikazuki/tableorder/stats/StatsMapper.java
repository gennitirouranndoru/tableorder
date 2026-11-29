package com.mikazuki.tableorder.stats;

import java.time.LocalDateTime;
import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 売上統計の集計。期間は start 以上 end 未満の closed_at。
 */
@Mapper
public interface StatsMapper {

	/** 期間の売上合計・組数・客数。対象が無ければ各値 0 の 1 行 */
	SalesSummaryRow selectSummary(@Param("start") LocalDateTime start, @Param("end") LocalDateTime end);

	/** 期間の商品ごとの有効数量と金額。有効数量が 0 の商品は含まない。順序は不定 */
	List<DishSalesRow> selectDishSales(@Param("start") LocalDateTime start, @Param("end") LocalDateTime end);

	/** 期間の時間帯（closed_at の時）ごとの売上と組数。対象のある時間帯だけ */
	List<HourlySalesRow> selectHourlySales(@Param("start") LocalDateTime start, @Param("end") LocalDateTime end);
}
