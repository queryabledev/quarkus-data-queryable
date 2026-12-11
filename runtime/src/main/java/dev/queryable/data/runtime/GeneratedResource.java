package dev.queryable.data.runtime;

import java.lang.reflect.Field;
import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import jakarta.data.Order;
import jakarta.data.page.PageRequest;
import jakarta.data.restrict.Restriction;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import jakarta.persistence.metamodel.SingularAttribute;
import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.core.Response;

import org.hibernate.Session;
import org.hibernate.SharedSessionContract;
import org.hibernate.StatelessSession;
import org.hibernate.query.restriction.JakartaDataRestriction;

import dev.queryable.data.QOrders;
import io.quarkus.data.hibernate.ManagedRepository;
import io.quarkus.data.hibernate.RecordRepository;
import io.quarkus.data.hibernate.record.blocking.BlockingRecordEntity;
import io.quarkus.data.hibernate.runtime.spi.PanacheBlockingOperations;
import io.quarkus.data.hibernate.runtime.spi.PanacheOperations;

public abstract class GeneratedResource<T> {
    @Inject
    EntityManager entityManager;

    private final Class<T> entity;

    protected GeneratedResource(Class<T> entity) {
        this.entity = entity;
    }

    protected Response listInternal(Restriction<T> restriction, PageRequest page, Order<T> order) {
        return Response.ok(repository().search(restriction, page, QOrders.withDefault(entity, order))).build();
    }

    protected Response countInternal() {
        return Response.ok(repository().count()).build();
    }

    protected Response getInternal(String id) {
        T value = repository().findById(convertId(id));
        return value == null ? Response.status(Response.Status.NOT_FOUND).build() : Response.ok(value).build();
    }

    protected Response createInternal(T value) {
        if (value == null) {
            throw new BadRequestException("Entity body is required");
        }
        repository().create(value);
        return Response.status(Response.Status.CREATED).entity(value).build();
    }

    protected Response updateInternal(String id, T value) {
        if (value == null) {
            throw new BadRequestException("Entity body is required");
        }
        Object key = convertId(id);
        T existing = repository().findById(key);
        if (existing == null) {
            return Response.status(Response.Status.NOT_FOUND).build();
        }
        Object supplied = entityManager.getEntityManagerFactory().getPersistenceUnitUtil().getIdentifier(value);
        if (supplied == null) {
            setId(value, key);
        } else if (!Objects.equals(supplied, key)) {
            throw new BadRequestException("Entity id does not match path id");
        }
        return Response.ok(repository().updateValue(value)).build();
    }

    protected Response deleteInternal(String id) {
        T value = repository().findById(convertId(id));
        if (value == null) {
            return Response.status(Response.Status.NOT_FOUND).build();
        }
        repository().delete(value);
        return Response.noContent().build();
    }

    private Repository repository() {
        return BlockingRecordEntity.class.isAssignableFrom(entity) ? new RecordAdapter() : new ManagedAdapter();
    }

    private SingularAttribute<? super T, ?> idAttribute() {
        var type = entityManager.getMetamodel().entity(entity);
        if (!type.hasSingleIdAttribute()) {
            throw new IllegalStateException("@QRs requires a single basic identifier: " + entity.getName());
        }
        return type.getId(type.getIdType().getJavaType());
    }

    private Object convertId(String value) {
        Class<?> type = idAttribute().getJavaType();
        try {
            if (type == String.class) {
                return value;
            }
            if (type == Long.class || type == long.class) {
                return Long.valueOf(value);
            }
            if (type == Integer.class || type == int.class) {
                return Integer.valueOf(value);
            }
            if (type == UUID.class) {
                return UUID.fromString(value);
            }
        } catch (IllegalArgumentException e) {
            throw new BadRequestException("Invalid entity id", e);
        }
        throw new IllegalStateException("Unsupported @QRs identifier type: " + type.getName());
    }

    private void setId(T value, Object key) {
        Member member = idAttribute().getJavaMember();
        try {
            if (member instanceof Field field) {
                field.setAccessible(true);
                field.set(value, key);
            } else if (member instanceof Method getter) {
                String name = getter.getName();
                String suffix = name.startsWith("get") ? name.substring(3) : name.startsWith("is") ? name.substring(2) : "";
                if (suffix.isEmpty()) {
                    throw new IllegalStateException("Unsupported identifier getter: " + name);
                }
                Method setter = getter.getDeclaringClass().getDeclaredMethod("set" + suffix, getter.getReturnType());
                setter.setAccessible(true);
                setter.invoke(value, key);
            } else {
                throw new IllegalStateException("Unsupported identifier member: " + member);
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Unable to set entity identifier", e);
        }
    }

    private abstract class Repository {
        abstract PanacheBlockingOperations operations();

        abstract SharedSessionContract session();

        public T findById(Object id) {
            return entity.cast(operations().findById(entity, id));
        }

        abstract void create(T value);

        abstract T updateValue(T value);

        public Void delete(T value) {
            return operations().delete(value);
        }

        public Long count() {
            return operations().count(entity);
        }

        List<T> search(Restriction<T> restriction, PageRequest page, Order<T> order) {
            var builder = session().getCriteriaBuilder();
            var query = builder.createQuery(entity);
            var root = query.from(entity);
            JakartaDataRestriction.applyRestriction(restriction, query, root, builder);
            JakartaDataRestriction.applyOrder(order, query, root, builder);
            long offset;
            try {
                offset = Math.multiplyExact(page.pageNumber() - 1, page.size());
            } catch (ArithmeticException e) {
                throw new BadRequestException("Page offset is too large", e);
            }
            if (offset > Integer.MAX_VALUE) {
                throw new BadRequestException("Page offset is too large");
            }
            return session().createSelectionQuery(query).setFirstResult((int) offset)
                    .setMaxResults(page.size()).getResultList();
        }
    }

    private final class ManagedAdapter extends Repository implements ManagedRepository.CustomId<T, Object> {
        @Override
        PanacheBlockingOperations operations() {
            return PanacheOperations.getBlockingManaged();
        }

        @Override
        public Session getSession() {
            return operations().getSession(entity);
        }

        @Override
        SharedSessionContract session() {
            return getSession();
        }

        @Override
        public Void persist(T value) {
            return operations().persist(value);
        }

        @Override
        void create(T value) {
            persist(value);
            entityManager.flush();
        }

        @Override
        T updateValue(T value) {
            return getSession().merge(value);
        }
    }

    private final class RecordAdapter extends Repository implements RecordRepository.CustomId<T, Object> {
        @Override
        PanacheBlockingOperations operations() {
            return PanacheOperations.getBlockingStateless();
        }

        @Override
        public StatelessSession getSession() {
            return operations().getStatelessSession(entity);
        }

        @Override
        SharedSessionContract session() {
            return getSession();
        }

        @Override
        public Void insert(T value) {
            return operations().insert(value);
        }

        @Override
        public Void update(T value) {
            return operations().update(value);
        }

        @Override
        void create(T value) {
            insert(value);
        }

        @Override
        T updateValue(T value) {
            update(value);
            return value;
        }
    }
}
