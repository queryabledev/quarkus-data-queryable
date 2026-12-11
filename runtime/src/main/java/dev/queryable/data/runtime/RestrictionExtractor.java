package dev.queryable.data.runtime;

import java.math.BigDecimal;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

import jakarta.data.metamodel.ComparableAttribute;
import jakarta.data.metamodel.TextAttribute;
import jakarta.data.restrict.Restrict;
import jakarta.data.restrict.Restriction;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.metamodel.Attribute.PersistentAttributeType;
import jakarta.persistence.metamodel.EntityType;
import jakarta.persistence.metamodel.SingularAttribute;
import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.core.MultivaluedMap;

import org.jboss.resteasy.reactive.server.core.ResteasyReactiveRequestContext;
import org.jboss.resteasy.reactive.server.core.parameters.ParameterExtractor;

import io.quarkus.arc.Arc;
import io.quarkus.runtime.annotations.RecordableConstructor;

public final class RestrictionExtractor implements ParameterExtractor {
    private final String entityName;
    private final List<FilterField> fields;
    private volatile Configuration configuration;

    @RecordableConstructor
    public RestrictionExtractor(String entityName, List<FilterField> fields) {
        this.entityName = entityName;
        this.fields = List.copyOf(fields);
    }

    public String getEntityName() {
        return entityName;
    }

    public List<FilterField> getFields() {
        return fields;
    }

    public static final class FilterField {
        private final String name;
        private final String equalAlias;
        private final String equality;
        private final String likeAlias;
        private final String positive;

        @RecordableConstructor
        public FilterField(String name, String equalAlias, String equality, String likeAlias, String positive) {
            this.name = name;
            this.equalAlias = equalAlias;
            this.equality = equality;
            this.likeAlias = likeAlias;
            this.positive = positive;
        }

        public String getName() {
            return name;
        }

        public String getEqualAlias() {
            return equalAlias;
        }

        public String getEquality() {
            return equality;
        }

        public String getLikeAlias() {
            return likeAlias;
        }

        public String getPositive() {
            return positive;
        }
    }

    private record ResolvedField(FilterField field, Class<?> type) {
    }

    private record Configuration(Class<?> entity, List<ResolvedField> fields, Set<String> allowed) {
    }

    @Override
    public Object extractParameter(ResteasyReactiveRequestContext context) {
        Configuration config = configuration();
        return extract(config.entity(), config, context.getUriInfo().getQueryParameters());
    }

    private Configuration configuration() {
        Configuration result = configuration;
        if (result != null) {
            return result;
        }
        synchronized (this) {
            if (configuration == null) {
                configuration = resolveConfiguration();
            }
            return configuration;
        }
    }

    private Configuration resolveConfiguration() {
        Class<?> entity;
        try {
            entity = Class.forName(entityName, false, Thread.currentThread().getContextClassLoader());
        } catch (ClassNotFoundException e) {
            throw new IllegalStateException("Queryable entity not found: " + entityName, e);
        }
        EntityManagerFactory emf = Arc.container().instance(EntityManagerFactory.class).get();
        EntityType<?> entityType = emf.getMetamodel().entity(entity);
        List<ResolvedField> resolved = new ArrayList<>();
        Set<String> allowed = new HashSet<>();
        for (FilterField field : fields) {
            SingularAttribute<?, ?> attribute;
            try {
                attribute = entityType.getSingularAttribute(field.name);
            } catch (IllegalArgumentException e) {
                throw new IllegalStateException("Annotated field is not a singular entity attribute: "
                        + entityName + "." + field.name, e);
            }
            if (attribute.getPersistentAttributeType() != PersistentAttributeType.BASIC && !attribute.isId()) {
                throw new IllegalStateException("Annotated field must be a basic attribute: " + entityName + "." + field.name);
            }
            if (field.equalAlias != null) {
                register(allowed, field.equality, "in." + field.equalAlias, "range." + field.equalAlias,
                        "erange." + field.equalAlias);
            }
            if (field.likeAlias != null) {
                if (attribute.getJavaType() != String.class) {
                    throw new IllegalStateException("@QLike requires a String field: " + entityName + "." + field.name);
                }
                register(allowed, field.positive, "notlike." + field.likeAlias, "ie." + field.likeAlias,
                        "nie." + field.likeAlias);
            }
            resolved.add(new ResolvedField(field, attribute.getJavaType()));
        }
        return new Configuration(entity, List.copyOf(resolved), Set.copyOf(allowed));
    }

    private <T> Restriction<T> extract(Class<T> entity, Configuration configuration,
            MultivaluedMap<String, String> parameters) {
        List<Restriction<T>> restrictions = new ArrayList<>();
        for (ResolvedField resolved : configuration.fields()) {
            FilterField field = resolved.field();
            if (field.equalAlias != null) {
                addTyped(entity, field.name, field.equalAlias, field.equality, resolved.type(), parameters, restrictions);
            }
            if (field.likeAlias != null) {
                addLike(entity, field.name, field.likeAlias, field.positive, parameters, restrictions);
            }
        }
        for (String name : parameters.keySet()) {
            if (List.of("not.", "ne.", "from.", "gt.", "efrom.", "gte.", "to.", "lt.", "eto.", "lte.",
                    "or.").stream().anyMatch(name::startsWith)) {
                throw new BadRequestException("Filter operator is not supported by this prototype: " + name);
            }
            if (List.of("obj.", "in.", "range.", "erange.", "like.", "notlike.", "ie.", "nie.")
                    .stream().anyMatch(name::startsWith) && !configuration.allowed().contains(name)) {
                throw new BadRequestException("Unsupported filter: " + name);
            }
        }
        return restrictions.isEmpty() ? Restrict.unrestricted() : Restrict.all(restrictions);
    }

    private static void register(Set<String> allowed, String... names) {
        for (String name : names) {
            if (!allowed.add(name)) {
                throw new IllegalStateException("Duplicate query parameter mapping: " + name);
            }
        }
    }

    private static <T> void addTyped(Class<T> entity, String field, String alias, String equality, Class<?> type,
            MultivaluedMap<String, String> parameters, List<Restriction<T>> output) {
        if (type == String.class) {
            add(entity, field, alias, equality, String.class, Function.identity(), parameters, output);
        } else if (type == Integer.class || type == int.class) {
            add(entity, field, alias, equality, Integer.class, Integer::valueOf, parameters, output);
        } else if (type == Long.class || type == long.class) {
            add(entity, field, alias, equality, Long.class, Long::valueOf, parameters, output);
        } else if (type == BigDecimal.class) {
            add(entity, field, alias, equality, BigDecimal.class, BigDecimal::new, parameters, output);
        } else if (type == Boolean.class || type == boolean.class) {
            add(entity, field, alias, equality, Boolean.class, RestrictionExtractor::parseBoolean, parameters, output);
        } else if (type == LocalDate.class) {
            add(entity, field, alias, equality, LocalDate.class, LocalDate::parse, parameters, output);
        } else if (type == LocalDateTime.class) {
            add(entity, field, alias, equality, LocalDateTime.class, LocalDateTime::parse, parameters, output);
        } else if (type == UUID.class) {
            add(entity, field, alias, equality, UUID.class, UUID::fromString, parameters, output);
        } else {
            throw new IllegalStateException("Unsupported @Q field type: " + field + " (" + type.getName() + ")");
        }
    }

    private static <T, V extends Comparable<? super V>> void add(Class<T> entity, String field, String alias,
            String equality, Class<V> type, Function<String, V> converter, MultivaluedMap<String, String> parameters,
            List<Restriction<T>> output) {
        ComparableAttribute<T, V> attribute = ComparableAttribute.of(entity, field, type);
        for (String operator : List.of("equal", "in", "range", "erange")) {
            String name = operator.equals("equal") ? equality : operator + "." + alias;
            String value = single(parameters, name);
            if (value == null) {
                continue;
            }
            if ((operator.equals("range") || operator.equals("erange"))
                    && (type.equals(String.class) || type.equals(Boolean.class) || type.equals(UUID.class))) {
                throw new BadRequestException("Range is not supported for field: " + field);
            }
            String[] parts = operator.equals("equal") ? new String[] { value } : value.split(",", -1);
            if ((operator.equals("range") || operator.equals("erange")) && parts.length != 2) {
                throw new BadRequestException("Range requires two values: " + name);
            }
            List<V> values = new ArrayList<>();
            for (String part : parts) {
                if (part.isBlank()) {
                    throw new BadRequestException("Empty filter value: " + name);
                }
                try {
                    values.add(converter.apply(part.trim()));
                } catch (IllegalArgumentException | DateTimeException e) {
                    throw new BadRequestException("Invalid filter value: " + name, e);
                }
            }
            switch (operator) {
                case "equal" -> output.add(attribute.equalTo(values.get(0)));
                case "in" -> output.add(attribute.in(values));
                case "range", "erange" -> {
                    if (values.get(0).compareTo(values.get(1)) > 0) {
                        throw new BadRequestException("Range bounds are reversed: " + name);
                    }
                    if (operator.equals("erange")) {
                        output.add(attribute.between(values.get(0), values.get(1)));
                    } else {
                        output.add(attribute.greaterThan(values.get(0)));
                        output.add(attribute.lessThan(values.get(1)));
                    }
                }
                default -> throw new IllegalStateException("Unexpected filter operator");
            }
        }
    }

    private static <T> void addLike(Class<T> entity, String field, String alias, String positive,
            MultivaluedMap<String, String> parameters, List<Restriction<T>> output) {
        TextAttribute<T> attribute = TextAttribute.of(entity, field);
        String value = single(parameters, positive);
        if (value != null && !value.isBlank()) {
            output.add(attribute.lower().like("%" + value.toLowerCase(Locale.ROOT) + "%"));
        }
        value = single(parameters, "notlike." + alias);
        if (value != null && !value.isBlank()) {
            output.add(attribute.lower().notLike("%" + value.toLowerCase(Locale.ROOT) + "%"));
        }
        if (parameters.containsKey("ie." + alias)) {
            single(parameters, "ie." + alias);
            output.add(attribute.equalTo(""));
        }
        if (parameters.containsKey("nie." + alias)) {
            single(parameters, "nie." + alias);
            output.add(attribute.equalTo("").negate());
        }
    }

    private static String single(MultivaluedMap<String, String> parameters, String name) {
        List<String> values = parameters.get(name);
        if (values == null) {
            return null;
        }
        if (values.size() != 1) {
            throw new BadRequestException("Parameter must occur once: " + name);
        }
        return values.get(0);
    }

    private static Boolean parseBoolean(String value) {
        if (!value.equalsIgnoreCase("true") && !value.equalsIgnoreCase("false")) {
            throw new IllegalArgumentException("Expected true or false");
        }
        return Boolean.valueOf(value);
    }
}
