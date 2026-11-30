package com.mikazuki.tableorder.menu;

import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface DishMapper {

	/**
	 * 論理削除されていない商品を、カテゴリの表示順、商品の表示順、ID の順に取得する。
	 * categoryId が null なら全カテゴリ
	 */
	List<DishRow> selectAll(@Param("categoryId") Long categoryId);

	/** 表示中で論理削除されていない商品を、カテゴリの表示順、商品の表示順、ID の順に取得する */
	List<DishRow> selectVisible();

	/** 論理削除されていない商品を 1 件取得する。無ければ null */
	DishRow selectById(@Param("dishId") long dishId);

	/**
	 * 商品を追加する。sortOrder が null ならそのカテゴリの最大 + 1（無ければ 1）。
	 * 採番した ID を dishId に設定する
	 */
	int insert(DishInsertParam param);

	/** 商品の内容を更新する。表示／非表示と売り切れは変えない。対象が無ければ 0 を返す */
	int update(@Param("dishId") long dishId, @Param("request") UpdateDishRequest request);

	/** 商品を論理削除する。対象が無ければ 0 を返す */
	int delete(@Param("dishId") long dishId);

	/** 表示／非表示を更新する。対象が無ければ 0 を返す */
	int updateVisible(@Param("dishId") long dishId, @Param("visible") boolean visible);

	/** 売り切れを更新する。対象が無ければ 0 を返す */
	int updateSoldOut(@Param("dishId") long dishId, @Param("soldOut") boolean soldOut);
}
