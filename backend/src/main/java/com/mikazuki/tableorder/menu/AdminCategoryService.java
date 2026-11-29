package com.mikazuki.tableorder.menu;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.mikazuki.tableorder.common.BusinessException;
import com.mikazuki.tableorder.common.ErrorCode;
import com.mikazuki.tableorder.common.ValidationErrorData;

/**
 * 店舗側のカテゴリ管理（F-S-09、US-19）。
 */
@Service
public class AdminCategoryService {

	private final CategoryMapper categoryMapper;

	public AdminCategoryService(CategoryMapper categoryMapper) {
		this.categoryMapper = categoryMapper;
	}

	/** カテゴリ一覧（API 詳細仕様 5.12） */
	@Transactional(readOnly = true)
	public CategoryListResponse getCategories() {
		return toListResponse(categoryMapper.selectAll());
	}

	/** カテゴリを追加する（API 詳細仕様 5.13） */
	@Transactional
	public CategoryResponse addCategory(String name) {
		CategoryRow row = new CategoryRow();
		row.setName(name);
		categoryMapper.insert(row);
		return CategoryResponse.from(categoryMapper.selectById(row.getCategoryId()));
	}

	/** カテゴリ名を更新する。表示順は変えない（API 詳細仕様 5.14） */
	@Transactional
	public CategoryResponse updateCategory(long categoryId, String name) {
		if (categoryMapper.updateName(categoryId, name) == 0) {
			throw new BusinessException(ErrorCode.NOT_FOUND);
		}
		return CategoryResponse.from(categoryMapper.selectById(categoryId));
	}

	/**
	 * カテゴリを論理削除する（API 詳細仕様 5.15、US-19 受け入れ条件 3）。
	 * カテゴリの行をロックしてから商品数を数え、同時に商品が追加されても商品の残るカテゴリを削除しないようにする。
	 * 商品の追加・カテゴリ変更の側でも、移し先のカテゴリの行をロックする
	 */
	@Transactional
	public void deleteCategory(long categoryId) {
		if (categoryMapper.selectIdForUpdate(categoryId) == null) {
			throw new BusinessException(ErrorCode.NOT_FOUND);
		}
		int dishCount = categoryMapper.countDishes(categoryId);
		if (dishCount > 0) {
			throw new BusinessException(ErrorCode.CATEGORY_HAS_DISHES,
					"このカテゴリには商品が " + dishCount + " 件登録されているため削除できません。"
							+ "先に商品を削除するか、別のカテゴリに移してください",
					null);
		}
		categoryMapper.delete(categoryId);
	}

	/**
	 * 表示順を一括更新する（API 詳細仕様 5.16、US-19 受け入れ条件 2）。
	 * 全カテゴリの行をロックしてから検証し、同時に追加・削除されても一部のカテゴリが漏れないようにする
	 */
	@Transactional
	public CategoryListResponse updateSortOrder(List<Long> categoryIds) {
		Set<Long> currentIds = new HashSet<>(categoryMapper.selectAllIdsForUpdate());
		Set<Long> requestedIds = new HashSet<>(categoryIds);
		if (requestedIds.contains(null) || requestedIds.size() != categoryIds.size()
				|| !requestedIds.equals(currentIds)) {
			throw new BusinessException(ErrorCode.VALIDATION_ERROR, ErrorCode.VALIDATION_ERROR.getDefaultMessage(),
					ValidationErrorData.of("categoryIds",
							"すべてのカテゴリを 1 回ずつ指定してください。画面を再読み込みしてからやり直してください"));
		}
		for (int i = 0; i < categoryIds.size(); i++) {
			categoryMapper.updateSortOrder(categoryIds.get(i), i + 1);
		}
		return toListResponse(categoryMapper.selectAll());
	}

	private static CategoryListResponse toListResponse(List<CategoryRow> rows) {
		return new CategoryListResponse(rows.stream().map(CategoryResponse::from).toList());
	}
}
