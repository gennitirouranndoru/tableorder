package com.mikazuki.tableorder.cart;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.mikazuki.tableorder.common.BusinessException;
import com.mikazuki.tableorder.common.DishUnavailableData;
import com.mikazuki.tableorder.common.ErrorCode;
import com.mikazuki.tableorder.common.ValidationErrorData;
import com.mikazuki.tableorder.realtime.RealtimeMessageType;
import com.mikazuki.tableorder.realtime.RealtimePublisher;
import com.mikazuki.tableorder.session.CustomerSessionService;
import com.mikazuki.tableorder.session.TableSession;

/**
 * 共有カート（F-C-04、US-04）。変更のたびにカート全体を同じ利用セッションの端末に送る（技術設計書 10.3）。
 */
@Service
public class CartService {

	/** カートの数量の下限（API 詳細仕様 1.2） */
	public static final int MIN_QUANTITY = 1;
	/** カートの数量の上限。加算後もこれ以下（API 詳細仕様 1.2） */
	public static final int MAX_QUANTITY = 20;

	private final CartMapper cartMapper;
	private final CustomerSessionService customerSessionService;
	private final RealtimePublisher realtimePublisher;

	public CartService(CartMapper cartMapper, CustomerSessionService customerSessionService,
			RealtimePublisher realtimePublisher) {
		this.cartMapper = cartMapper;
		this.customerSessionService = customerSessionService;
		this.realtimePublisher = realtimePublisher;
	}

	/** カートを取得する（API 詳細仕様 4.5） */
	@Transactional(readOnly = true)
	public CartResponse getCart(String sessionToken) {
		TableSession session = customerSessionService.getOpenSession(sessionToken);
		return CartResponse.from(cartMapper.selectItems(session.getId()));
	}

	/**
	 * カートに商品を追加する。同じ商品があれば数量を加算する（API 詳細仕様 4.6）。
	 * 利用セッションの行をロックしてから数量を読むため、同時に追加しても加算後の上限を超えない
	 */
	@Transactional
	public CartResponse addItem(String sessionToken, long dishId, int quantity) {
		TableSession session = customerSessionService.lockOpenSession(sessionToken);

		CartDishRow dish = cartMapper.selectDish(dishId);
		if (dish == null) {
			throw new BusinessException(ErrorCode.VALIDATION_ERROR,
					ValidationErrorData.of("dishId", "商品が見つかりません"));
		}
		if (!dish.isAvailable()) {
			throw new BusinessException(ErrorCode.DISH_UNAVAILABLE, unavailableMessage(dish),
					DishUnavailableData.of(new DishUnavailableData.Dish(dish.getDishId(), dish.getName(),
							dish.isSoldOut(), dish.isVisible(), dish.isDeleted())));
		}

		Integer currentQuantity = cartMapper.selectQuantity(session.getId(), dishId);
		if (currentQuantity != null && currentQuantity + quantity > MAX_QUANTITY) {
			throw new BusinessException(ErrorCode.VALIDATION_ERROR, ValidationErrorData.of("quantity",
					"1 つの商品は " + MAX_QUANTITY + " 個までです（カートに " + currentQuantity + " 個あります）"));
		}
		cartMapper.insertOrAddQuantity(session.getId(), dishId, quantity);
		return publishCart(session);
	}

	/**
	 * カートにある商品の数量を変更する（API 詳細仕様 4.7）。カートに無ければ NOT_FOUND。
	 * 減らす操作もできるよう、売り切れになった商品でも変更できる（注文確定時に拒否する）
	 */
	@Transactional
	public CartResponse updateQuantity(String sessionToken, long dishId, int quantity) {
		TableSession session = customerSessionService.lockOpenSession(sessionToken);
		if (cartMapper.updateQuantity(session.getId(), dishId, quantity) == 0) {
			throw new BusinessException(ErrorCode.NOT_FOUND, "カートにこの商品がありません", null);
		}
		return publishCart(session);
	}

	/** カートから商品を削除する（API 詳細仕様 4.8）。カートに無ければ NOT_FOUND */
	@Transactional
	public CartResponse removeItem(String sessionToken, long dishId) {
		TableSession session = customerSessionService.lockOpenSession(sessionToken);
		if (cartMapper.deleteItem(session.getId(), dishId) == 0) {
			throw new BusinessException(ErrorCode.NOT_FOUND, "カートにこの商品がありません", null);
		}
		return publishCart(session);
	}

	/** カート全体を読み直し、同じ利用セッションの端末に送る（US-04）。送信はコミット後 */
	private CartResponse publishCart(TableSession session) {
		CartResponse cart = CartResponse.from(cartMapper.selectItems(session.getId()));
		realtimePublisher.sendToSession(session.getSessionToken(), RealtimeMessageType.CART_UPDATED, cart);
		return cart;
	}

	// 非表示・削除済みは顧客に見えない商品のため、売り切れと分けて伝える
	private static String unavailableMessage(CartDishRow dish) {
		if (dish.isVisible() && !dish.isDeleted()) {
			return dish.getName() + "は売り切れです";
		}
		return dish.getName() + "は現在ご注文いただけません";
	}
}
