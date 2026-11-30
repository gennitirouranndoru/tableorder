package com.mikazuki.tableorder.cart;

import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface CartMapper {

	/** カートに追加できるかの判定に使う商品を取得する。論理削除した商品も返す。無ければ null */
	CartDishRow selectDish(@Param("dishId") long dishId);

	/** カートにある商品の数量。無ければ null */
	Integer selectQuantity(@Param("sessionId") long sessionId, @Param("dishId") long dishId);

	/** カートに商品を追加する。同じ商品があれば数量を加算する */
	int insertOrAddQuantity(@Param("sessionId") long sessionId, @Param("dishId") long dishId,
			@Param("quantity") int quantity);

	/** カートにある商品の数量を変更する。更新した行数を返す（カートに無ければ 0） */
	int updateQuantity(@Param("sessionId") long sessionId, @Param("dishId") long dishId,
			@Param("quantity") int quantity);

	/** カートから商品を削除する。削除した行数を返す（カートに無ければ 0） */
	int deleteItem(@Param("sessionId") long sessionId, @Param("dishId") long dishId);

	/** カートを空にする（注文確定後） */
	int deleteAll(@Param("sessionId") long sessionId);

	/** カート明細を追加した順に取得する */
	List<CartItemRow> selectItems(@Param("sessionId") long sessionId);
}
