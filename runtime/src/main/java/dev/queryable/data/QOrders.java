package dev.queryable.data;

import java.util.ArrayList;
import java.util.List;

import jakarta.data.Order;
import jakarta.data.Sort;
import jakarta.persistence.EntityManager;

import io.quarkus.arc.Arc;

public final class QOrders {
    private QOrders() {
    }

    public static <T> Order<T> withDefault(Class<T> entity, Order<T> order) {
        if (order != null && !order.sorts().isEmpty()) {
            return order;
        }
        QOrderBy annotation = entity.getAnnotation(QOrderBy.class);
        if (annotation == null) {
            return Order.by();
        }
        var entityType = Arc.container().instance(EntityManager.class).get().getMetamodel().entity(entity);
        List<Sort<T>> sorts = new ArrayList<>();
        for (String token : annotation.value().split(",", -1)) {
            String[] parts = token.trim().split("\\s+");
            if (parts.length > 2 || parts[0].isBlank()
                    || (parts.length == 2 && !parts[1].equalsIgnoreCase("asc") && !parts[1].equalsIgnoreCase("desc"))) {
                throw new IllegalStateException("Invalid @QOrderBy: " + annotation.value());
            }
            try {
                entityType.getSingularAttribute(parts[0]);
            } catch (IllegalArgumentException e) {
                throw new IllegalStateException("Invalid @QOrderBy field: " + parts[0], e);
            }
            sorts.add(parts.length == 2 && parts[1].equalsIgnoreCase("desc")
                    ? Sort.desc(parts[0]) : Sort.asc(parts[0]));
        }
        return Order.by(sorts);
    }
}
