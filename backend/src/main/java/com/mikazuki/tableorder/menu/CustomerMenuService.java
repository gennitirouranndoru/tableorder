package com.mikazuki.tableorder.menu;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 顧客側のメニュー閲覧（F-C-03、US-03）。
 */
@Service
public class CustomerMenuService {

	private final CategoryMapper categoryMapper;
	private final DishMapper dishMapper;

	public CustomerMenuService(CategoryMapper categoryMapper, DishMapper dishMapper) {
		this.categoryMapper = categoryMapper;
		this.dishMapper = dishMapper;
	}

	/**
	 * 表示中の商品をカテゴリごとにまとめて返す（API 詳細仕様 4.4）。
	 * カテゴリは表示順、商品は表示順・ID の順。表示できる商品が無いカテゴリは含めない。
	 * 同じトランザクションで読み、カテゴリと商品の取得の間に変更されても食い違わないようにする
	 */
	@Transactional(readOnly = true)
	public MenuResponse getMenu() {
		Map<Long, List<MenuDishResponse>> dishesByCategory = new LinkedHashMap<>();
		for (DishRow row : dishMapper.selectVisible()) {
			dishesByCategory.computeIfAbsent(row.getCategoryId(), id -> new ArrayList<>())
					.add(MenuDishResponse.from(row));
		}
		List<MenuCategoryResponse> categories = new ArrayList<>();
		for (CategoryRow category : categoryMapper.selectAll()) {
			List<MenuDishResponse> dishes = dishesByCategory.get(category.getCategoryId());
			if (dishes != null) {
				categories.add(new MenuCategoryResponse(category.getCategoryId(), category.getName(),
						category.getSortOrder(), dishes));
			}
		}
		return new MenuResponse(categories);
	}
}
