package dev.queryable.data.deployment;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.jboss.jandex.AnnotationInstance;
import org.jboss.jandex.AnnotationTarget;
import org.jboss.jandex.ClassInfo;
import org.jboss.jandex.DotName;
import org.jboss.jandex.IndexView;
import org.jboss.jandex.Indexer;
import org.jboss.jandex.Type;
import org.jboss.resteasy.reactive.server.core.parameters.ParameterExtractor;
import org.jboss.resteasy.reactive.server.processor.scanning.MethodScanner;

import dev.queryable.data.runtime.RestrictionExtractor;
import dev.queryable.data.runtime.RestrictionExtractor.FilterField;
import dev.queryable.data.runtime.GeneratedResource;
import dev.queryable.data.Q;
import dev.queryable.data.QLike;
import dev.queryable.data.QRs;
import io.quarkus.data.hibernate.managed.reactive.ReactiveManagedEntity;
import io.quarkus.data.hibernate.record.reactive.ReactiveRecordEntity;
import io.quarkus.data.hibernate.deployment.QuarkusDataEntityClassBuildItem;
import io.quarkus.deployment.annotations.BuildProducer;
import io.quarkus.deployment.annotations.BuildStep;
import io.quarkus.deployment.builditem.CombinedIndexBuildItem;
import io.quarkus.gizmo.ClassCreator;
import io.quarkus.gizmo.MethodCreator;
import io.quarkus.gizmo.MethodDescriptor;
import io.quarkus.resteasy.reactive.spi.GeneratedJaxRsResourceBuildItem;
import io.quarkus.resteasy.reactive.spi.GeneratedJaxRsResourceGizmoAdaptor;
import io.quarkus.resteasy.reactive.server.spi.MethodScannerBuildItem;
import jakarta.data.Order;
import jakarta.data.page.PageRequest;
import jakarta.data.restrict.Restriction;
import jakarta.persistence.Entity;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.Response;

public class QueryableProcessor {
    private static final DotName RESTRICTION = DotName.createSimple(Restriction.class);
    private static final DotName QRS = DotName.createSimple(QRs.class);
    private static final DotName Q = DotName.createSimple(Q.class);
    private static final DotName QLIKE = DotName.createSimple(QLike.class);

    @BuildStep
    void generateResources(CombinedIndexBuildItem index, BuildProducer<GeneratedJaxRsResourceBuildItem> resources,
            BuildProducer<QuarkusDataEntityClassBuildItem> entities) {
        Set<String> paths = new HashSet<>();
        Set<DotName> reactiveEntities = new HashSet<>();
        index.getIndex().getAllKnownImplementations(DotName.createSimple(ReactiveManagedEntity.class))
                .forEach(type -> reactiveEntities.add(type.name()));
        index.getIndex().getAllKnownImplementations(DotName.createSimple(ReactiveRecordEntity.class))
                .forEach(type -> reactiveEntities.add(type.name()));
        for (AnnotationInstance annotation : index.getIndex().getAnnotations(QRS)) {
            if (annotation.target().kind() != AnnotationTarget.Kind.CLASS
                    || !annotation.target().asClass().hasDeclaredAnnotation(DotName.createSimple(Entity.class))) {
                throw new IllegalStateException("@QRs requires a JPA entity");
            }
            String path = annotation.value().asString().replaceAll("^/+|/+$", "");
            if (path.isBlank() || path.contains("{") || path.contains("}") || !paths.add(path)) {
                throw new IllegalStateException("Invalid or duplicate @QRs path: " + path);
            }
            String entity = annotation.target().asClass().name().toString();
            if (reactiveEntities.contains(annotation.target().asClass().name())) {
                throw new IllegalStateException("@QRs does not yet support reactive entities: " + entity);
            }
            entities.produce(new QuarkusDataEntityClassBuildItem(annotation.target().asClass()));
            try (ClassCreator creator = ClassCreator.builder()
                    .classOutput(new GeneratedJaxRsResourceGizmoAdaptor(resources))
                    .className(entity + "_QueryableResource")
                    .superClass(GeneratedResource.class)
                    .build()) {
                creator.addAnnotation(Path.class).addValue("value", "/" + path);
                creator.addAnnotation(Produces.class).addValue("value", new String[] { "application/json" });
                creator.addAnnotation(Consumes.class).addValue("value", new String[] { "application/json" });
                MethodCreator constructor = creator.getMethodCreator("<init>", void.class);
                constructor.invokeSpecialMethod(MethodDescriptor.ofConstructor(GeneratedResource.class, Class.class),
                        constructor.getThis(), constructor.loadClass(entity));
                constructor.returnVoid();

                MethodCreator list = creator.getMethodCreator("list", Response.class,
                        Restriction.class, PageRequest.class, Order.class);
                String type = "L" + entity.replace('.', '/') + ";";
                list.setSignature("(Ljakarta/data/restrict/Restriction<" + type
                        + ">;Ljakarta/data/page/PageRequest;Ljakarta/data/Order<" + type
                        + ">;)Ljakarta/ws/rs/core/Response;");
                list.addAnnotation(GET.class);
                list.addAnnotation(Transactional.class);
                list.returnValue(list.invokeSpecialMethod(MethodDescriptor.ofMethod(GeneratedResource.class, "listInternal",
                        Response.class, Restriction.class, PageRequest.class, Order.class), list.getThis(),
                        list.getMethodParam(0), list.getMethodParam(1), list.getMethodParam(2)));

                simple(creator, "count", "countInternal", GET.class, "/count");
                MethodCreator get = creator.getMethodCreator("get", Response.class, String.class);
                get.addAnnotation(GET.class);
                get.addAnnotation(Path.class).addValue("value", "/{id}");
                get.addAnnotation(Transactional.class);
                get.getParameterAnnotations(0).addAnnotation(PathParam.class).addValue("value", "id");
                get.returnValue(get.invokeSpecialMethod(MethodDescriptor.ofMethod(GeneratedResource.class,
                        "getInternal", Response.class, String.class), get.getThis(), get.getMethodParam(0)));

                MethodCreator create = creator.getMethodCreator("create", Response.class.getName(), entity);
                create.addAnnotation(POST.class);
                create.addAnnotation(Transactional.class);
                create.returnValue(create.invokeSpecialMethod(MethodDescriptor.ofMethod(GeneratedResource.class,
                        "createInternal", Response.class, Object.class), create.getThis(), create.getMethodParam(0)));

                MethodCreator update = creator.getMethodCreator("update", Response.class.getName(),
                        String.class.getName(), entity);
                update.addAnnotation(PUT.class);
                update.addAnnotation(Path.class).addValue("value", "/{id}");
                update.addAnnotation(Transactional.class);
                update.getParameterAnnotations(0).addAnnotation(PathParam.class).addValue("value", "id");
                update.returnValue(update.invokeSpecialMethod(MethodDescriptor.ofMethod(GeneratedResource.class,
                        "updateInternal", Response.class, String.class, Object.class), update.getThis(),
                        update.getMethodParam(0), update.getMethodParam(1)));

                MethodCreator delete = creator.getMethodCreator("delete", Response.class, String.class);
                delete.addAnnotation(DELETE.class);
                delete.addAnnotation(Path.class).addValue("value", "/{id}");
                delete.addAnnotation(Transactional.class);
                delete.getParameterAnnotations(0).addAnnotation(PathParam.class).addValue("value", "id");
                delete.returnValue(delete.invokeSpecialMethod(MethodDescriptor.ofMethod(GeneratedResource.class,
                        "deleteInternal", Response.class, String.class), delete.getThis(), delete.getMethodParam(0)));
            }
        }
    }

    private static void simple(ClassCreator creator, String methodName, String delegate,
            Class<? extends java.lang.annotation.Annotation> verb, String path) {
        MethodCreator method = creator.getMethodCreator(methodName, Response.class);
        method.addAnnotation(verb);
        method.addAnnotation(Path.class).addValue("value", path);
        method.addAnnotation(Transactional.class);
        method.returnValue(method.invokeSpecialMethod(MethodDescriptor.ofMethod(GeneratedResource.class,
                delegate, Response.class), method.getThis()));
    }

    @BuildStep
    MethodScannerBuildItem restrictions(CombinedIndexBuildItem combinedIndex) {
        IndexView index = combinedIndex.getIndex();
        return new MethodScannerBuildItem(new MethodScanner() {
            @Override
            public ParameterExtractor handleCustomParameter(Type type, Map<DotName, AnnotationInstance> annotations,
                    boolean field, Map<String, Object> context) {
                if (!type.name().equals(RESTRICTION)) {
                    return null;
                }
                if (field || type.kind() != Type.Kind.PARAMETERIZED_TYPE
                        || type.asParameterizedType().arguments().size() != 1
                        || type.asParameterizedType().arguments().get(0).kind() != Type.Kind.CLASS) {
                    throw new IllegalArgumentException("Expected a Restriction<Entity> method parameter");
                }
                DotName entity = type.asParameterizedType().arguments().get(0).name();
                return new RestrictionExtractor(entity.toString(), filterFields(index, entity));
            }
        });
    }

    static List<FilterField> filterFields(IndexView index, DotName entity) {
        List<FilterField> fields = new ArrayList<>();
        Set<String> allowed = new HashSet<>();
        for (DotName name = entity; name != null && !name.toString().equals(Object.class.getName());) {
            ClassInfo type = index.getClassByName(name);
            if (type == null) {
                String resource = name.toString().replace('.', '/') + ".class";
                try (InputStream stream = Thread.currentThread().getContextClassLoader().getResourceAsStream(resource)) {
                    if (stream == null) {
                        throw new IllegalStateException("Queryable entity superclass not found: " + name);
                    }
                    Indexer indexer = new Indexer();
                    indexer.index(stream);
                    type = indexer.complete().getClassByName(name);
                } catch (IOException e) {
                    throw new IllegalStateException("Unable to index queryable entity class: " + name, e);
                }
            }
            for (var field : type.fieldsInDeclarationOrder()) {
                AnnotationInstance equal = field.declaredAnnotation(Q);
                AnnotationInstance like = field.declaredAnnotation(QLIKE);
                if (equal == null && like == null) {
                    continue;
                }
                String equalAlias = alias(equal, field.name());
                String likeAlias = alias(like, field.name());
                String equality = parameter(equal, equalAlias, "obj");
                String positive = parameter(like, likeAlias, "like");
                if (equal != null) {
                    register(allowed, equality, "in." + equalAlias, "range." + equalAlias, "erange." + equalAlias);
                }
                if (like != null) {
                    register(allowed, positive, "notlike." + likeAlias, "ie." + likeAlias, "nie." + likeAlias);
                }
                fields.add(new FilterField(field.name(), equalAlias, equality, likeAlias, positive));
            }
            name = type.superName();
        }
        return fields;
    }

    private static void register(Set<String> allowed, String... names) {
        for (String name : names) {
            if (!allowed.add(name)) {
                throw new IllegalStateException("Duplicate query parameter mapping: " + name);
            }
        }
    }

    private static String alias(AnnotationInstance annotation, String field) {
        if (annotation == null) {
            return null;
        }
        String name = annotation.value("name") == null ? "" : annotation.value("name").asString();
        return name.isBlank() ? field : name;
    }

    private static String parameter(AnnotationInstance annotation, String alias, String defaultPrefix) {
        if (annotation == null) {
            return null;
        }
        String prefix = annotation.value("prefix") == null ? defaultPrefix : annotation.value("prefix").asString();
        return prefix.isBlank() ? alias : prefix + "." + alias;
    }
}
