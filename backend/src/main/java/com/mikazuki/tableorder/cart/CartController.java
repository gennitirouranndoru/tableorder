package com.mikazuki.tableorder.cart;

import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.mikazuki.tableorder.common.ApiResponse;
import com.mikazuki.tableorder.session.CustomerSessionService;

import jakarta.validation.Valid;

/**
 * 顧客側の共有カート（API 詳細仕様 4.5〜4.8）。ヘッダー X-Session-Token で利用セッションを特定する。
 */
@RestController
@RequestMapping("/api/customer/cart")
public class CartController {

	private final CartService cartService;

	public CartController(CartService cartService) {
		this.cartService = cartService;
	}

	// トークンが無いときは CartService で UNAUTHORIZED にするため、ヘッダーは必須にしない

	@GetMapping
	public ApiResponse<CartResponse> getCart(
			@RequestHeader(value = CustomerSessionService.SESSION_TOKEN_HEADER, required = false) String sessionToken) {
		return ApiResponse.success(cartService.getCart(sessionToken));
	}

	@PostMapping("/items")
	public ApiResponse<CartResponse> addItem(
			@RequestHeader(value = CustomerSessionService.SESSION_TOKEN_HEADER, required = false) String sessionToken,
			@Valid @RequestBody AddCartItemRequest request) {
		CartResponse cart = cartService.addItem(sessionToken, request.dishId(), request.quantity());
		return ApiResponse.success("カートに追加しました", cart);
	}

	@PatchMapping("/items/{dishId}")
	public ApiResponse<CartResponse> updateQuantity(
			@RequestHeader(value = CustomerSessionService.SESSION_TOKEN_HEADER, required = false) String sessionToken,
			@PathVariable long dishId, @Valid @RequestBody UpdateCartItemRequest request) {
		CartResponse cart = cartService.updateQuantity(sessionToken, dishId, request.quantity());
		return ApiResponse.success("数量を変更しました", cart);
	}

	@DeleteMapping("/items/{dishId}")
	public ApiResponse<CartResponse> removeItem(
			@RequestHeader(value = CustomerSessionService.SESSION_TOKEN_HEADER, required = false) String sessionToken,
			@PathVariable long dishId) {
		CartResponse cart = cartService.removeItem(sessionToken, dishId);
		return ApiResponse.success("カートから削除しました", cart);
	}
}
