package com.mikazuki.tableorder.order;

import java.time.LocalDateTime;
import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface OrderMapper {

	/** orderedAt が from 以上 to 未満の注文（明細を除く）。新しい順 */
	List<AdminOrderRow> selectAdminOrders(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

	/** 利用セッションの注文（明細を除く）。注文時刻の昇順 */
	List<Order> selectOrdersBySessionId(@Param("sessionId") long sessionId);

	/** 指定した注文の明細。注文ごとに登録順 */
	List<OrderItem> selectItemsByOrderIds(@Param("orderIds") List<Long> orderIds);

	/** 注文明細が属する利用セッションの ID。明細が無ければ null */
	Long selectSessionIdByOrderItemId(@Param("orderItemId") long orderItemId);

	/** 注文明細の行をロックして取得する。無ければ null */
	OrderItem selectItemByIdForUpdate(@Param("orderItemId") long orderItemId);

	/** 取消数量を足す */
	int addCancelledQuantity(@Param("orderItemId") long orderItemId, @Param("quantity") int quantity);

	/** 利用セッションの税込合計（確定済みの注文明細の有効数量から求める） */
	int selectTotalAmount(@Param("sessionId") long sessionId);
}
