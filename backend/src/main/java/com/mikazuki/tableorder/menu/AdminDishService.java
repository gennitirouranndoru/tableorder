package com.mikazuki.tableorder.menu;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.mikazuki.tableorder.common.BusinessException;
import com.mikazuki.tableorder.common.ErrorCode;

/**
 * 店舗側の商品管理（F-S-10、US-20、US-21）。
 * 価格を変えても、確定済みの注文は注文明細に保存した単価のまま変わらない（US-20 受け入れ条件 3）。
 */
@Service
public class AdminDishService {

	private static final String CATEGORY_NOT_FOUND_MESSAGE = "カテゴリが見つかりません。画面を再読み込みしてからやり直してください";

	private final DishMapper dishMapper;
	private final CategoryMapper categoryMapper;

	public AdminDishService(DishMapper dishMapper, CategoryMapper categoryMapper) {
		this.dishMapper = dishMapper;
		this.categoryMapper = categoryMapper;
	}

	/** 商品一覧（API 詳細仕様 5.17）。categoryId が null なら全カテゴリ */
	@Transactional(readOnly = true)
	public DishListResponse getDishes(Long categoryId) {
		if (categoryId != null && categoryMapper.selectById(categoryId) == null) {
			throw new BusinessException(ErrorCode.NOT_FOUND, CATEGORY_NOT_FOUND_MESSAGE, null);
		}
		return new DishListResponse(dishMapper.selectAll(categoryId).stream().map(DishResponse::from).toList());
	}

	/** 商品を追加する（API 詳細仕様 5.18、US-20 受け入れ条件 1） */
	@Transactional
	public DishResponse addDish(AddDishRequest request) {
		lockCategory(request.categoryId());
		DishInsertParam param = new DishInsertParam(request);
		dishMapper.insert(param);
		return DishResponse.from(dishMapper.selectById(param.getDishId()));
	}

	/** 商品を更新する。表示／非表示と売り切れは変えない（API 詳細仕様 5.19） */
	@Transactional
	public DishResponse updateDish(long dishId, UpdateDishRequest request) {
		lockCategory(request.categoryId());
		if (dishMapper.update(dishId, request) == 0) {
			throw new BusinessException(ErrorCode.NOT_FOUND);
		}
		return DishResponse.from(dishMapper.selectById(dishId));
	}

	/** 商品を論理削除する。注文明細には商品名が残る（API 詳細仕様 5.20、US-20 受け入れ条件 5） */
	@Transactional
	public void deleteDish(long dishId) {
		if (dishMapper.delete(dishId) == 0) {
			throw new BusinessException(ErrorCode.NOT_FOUND);
		}
	}

	/** 表示／非表示を切り替える（API 詳細仕様 5.21、US-20 受け入れ条件 4） */
	@Transactional
	public DishVisibilityResponse updateVisible(long dishId, boolean visible) {
		if (dishMapper.updateVisible(dishId, visible) == 0) {
			throw new BusinessException(ErrorCode.NOT_FOUND);
		}
		return new DishVisibilityResponse(dishId, visible);
	}

	/** 売り切れを切り替える（API 詳細仕様 5.22、US-21） */
	@Transactional
	public DishSoldOutResponse updateSoldOut(long dishId, boolean soldOut) {
		if (dishMapper.updateSoldOut(dishId, soldOut) == 0) {
			throw new BusinessException(ErrorCode.NOT_FOUND);
		}
		return new DishSoldOutResponse(dishId, soldOut);
	}

	/**
	 * 商品を入れるカテゴリの行をロックし、論理削除されていないことを確かめる。
	 * カテゴリの削除と同時に行われても、削除したカテゴリに商品が残らないようにする（技術設計書 5.5）
	 */
	private void lockCategory(long categoryId) {
		if (categoryMapper.selectIdForUpdate(categoryId) == null) {
			throw new BusinessException(ErrorCode.NOT_FOUND, CATEGORY_NOT_FOUND_MESSAGE, null);
		}
	}
}
