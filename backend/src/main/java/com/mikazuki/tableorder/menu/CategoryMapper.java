package com.mikazuki.tableorder.menu;

import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface CategoryMapper {

	/** 論理削除されていないカテゴリを表示順に取得する */
	List<CategoryRow> selectAll();

	/** 論理削除されていないカテゴリを 1 件取得する。無ければ null */
	CategoryRow selectById(@Param("categoryId") long categoryId);

	/** カテゴリを追加する。表示順は既存の最大 + 1（無ければ 1）。採番した ID を row.categoryId に設定する */
	int insert(CategoryRow row);

	/** カテゴリ名を更新する。対象が無ければ 0 を返す */
	int updateName(@Param("categoryId") long categoryId, @Param("name") String name);

	/** 論理削除されていないカテゴリの行をロックし、ID を返す。無ければ null */
	Long selectIdForUpdate(@Param("categoryId") long categoryId);

	/** 論理削除されていないカテゴリの行をすべてロックし、ID を返す */
	List<Long> selectAllIdsForUpdate();

	/** カテゴリに紐づく、論理削除されていない商品の数 */
	int countDishes(@Param("categoryId") long categoryId);

	/** カテゴリを論理削除する */
	int delete(@Param("categoryId") long categoryId);

	/** 表示順を更新する */
	int updateSortOrder(@Param("categoryId") long categoryId, @Param("sortOrder") int sortOrder);
}
