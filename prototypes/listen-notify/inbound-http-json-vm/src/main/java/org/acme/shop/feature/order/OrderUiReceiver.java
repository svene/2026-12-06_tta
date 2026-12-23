package org.acme.shop.feature.order;

import org.acme.shop.cross.htmlrender.app.UiRouteName;
import org.acme.shop.cross.htmlrender.infra.UiRouteSource;
import org.acme.shop.cross.table.TableHandler;
import org.acme.shop.cross.table.UnknownTable;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.core.MultivaluedMap;

import java.util.Map;
import java.util.function.Function;

/**
 * The order slice's component routes: each builds the view model its template renders. Read only. TableOrders,
 * OrderForm and TableOrderList name their table with the query parameter {@code id}; an unknown or malformed table
 * number is a 404.
 */
@ApplicationScoped
public class OrderUiReceiver implements UiRouteSource {

	@Inject
	OrderHandler orderHandler;

	@Inject
	TableHandler tableHandler;

	@Override
	public Map<UiRouteName, Function<MultivaluedMap<String, String>, Object>> routes() {
		return Map.of(
			UiRouteName.TableOrders, query -> tableOrders(table(query.getFirst("id"))),
			UiRouteName.OrderForm, query -> OrderFormVM.of(table(query.getFirst("id"))),
			UiRouteName.TableOrderList, query -> list(table(query.getFirst("id"))),
			UiRouteName.KitchenPage, query -> new KitchenPageVM(kitchen()),
			UiRouteName.KitchenOrders, query -> kitchen());
	}

	/** The query parameter {@code id} as the number of an existing table; anything else is a 404. */
	private int table(String id) {
		if (id == null || !id.matches("\\d{1,9}")) {
			throw new NotFoundException("No such table: " + id);
		}
		return table(Integer.parseInt(id));
	}

	private int table(int number) {
		try {
			return tableHandler.table(number).table().number();
		} catch (UnknownTable e) {
			throw new NotFoundException("No such table: " + number);
		}
	}

	private TableOrdersVM tableOrders(int table) {
		return new TableOrdersVM(table, OrderFormVM.of(table), list(table));
	}

	private TableOrderListVM list(int table) {
		return TableOrderListVM.of(table, orderHandler.orders(table));
	}

	private KitchenOrdersVM kitchen() {
		return KitchenOrdersVM.of(orderHandler.orders());
	}
}
