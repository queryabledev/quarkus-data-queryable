package dev.queryable.data.deployment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.jboss.jandex.Index;
import org.jboss.jandex.DotName;
import org.junit.jupiter.api.Test;

import dev.queryable.data.Q;
import dev.queryable.data.QLike;
import dev.queryable.data.QRs;
import io.quarkus.data.hibernate.ManagedEntity;
import io.quarkus.data.hibernate.RecordEntity;
import io.quarkus.data.hibernate.managed.reactive.ReactiveManagedEntity;
import io.quarkus.data.hibernate.record.reactive.ReactiveRecordEntity;
import io.quarkus.deployment.builditem.CombinedIndexBuildItem;
import jakarta.persistence.Entity;

class QueryableProcessorTest {
    static class FilterBase {
        @Q(name = "title", prefix = "")
        @QLike(prefix = "contains")
        String name;
    }

    static class FilterChild extends FilterBase {
        @Q
        int cost;
    }

    static class DuplicateFilters {
        @Q(name = "shared")
        String first;
        @Q(name = "shared")
        String second;
    }

    @Entity
    @QRs("/reactive-record")
    static class ReactiveRecord extends RecordEntity.Reactive {
    }

    @Entity
    @QRs("/reactive-managed")
    static class ReactiveManaged extends ManagedEntity.Reactive {
    }

    @Entity
    @QRs("/reactive-custom-record")
    static class ReactiveCustomRecord implements RecordEntity.Reactive.CustomId {
    }

    @Entity
    @QRs("/reactive-custom-managed")
    static class ReactiveCustomManaged implements ManagedEntity.Reactive.CustomId {
    }

    @Test
    void rejectsReactiveEntitiesRatherThanUsingBlockingPersistence() throws Exception {
        assertRejected(ReactiveRecord.class, RecordEntity.Reactive.class, ReactiveRecordEntity.class);
        assertRejected(ReactiveManaged.class, ManagedEntity.Reactive.class, ReactiveManagedEntity.class);
        assertRejected(ReactiveCustomRecord.class, RecordEntity.Reactive.CustomId.class, ReactiveRecordEntity.class);
        assertRejected(ReactiveCustomManaged.class, ManagedEntity.Reactive.CustomId.class, ReactiveManagedEntity.class);
    }

    @Test
    void discoversInheritedFiltersEvenWhenSuperclassIsNotIndexed() throws Exception {
        var index = Index.of(FilterChild.class);
        var fields = QueryableProcessor.filterFields(index, DotName.createSimple(FilterChild.class));

        assertEquals(2, fields.size());
        assertEquals("cost", fields.get(0).getName());
        assertEquals("obj.cost", fields.get(0).getEquality());
        assertEquals("name", fields.get(1).getName());
        assertEquals("title", fields.get(1).getEqualAlias());
        assertEquals("title", fields.get(1).getEquality());
        assertEquals("contains.name", fields.get(1).getPositive());
    }

    @Test
    void rejectsDuplicateParameterMappingsAtBuildTime() throws Exception {
        var index = Index.of(DuplicateFilters.class);
        var error = assertThrows(IllegalStateException.class,
                () -> QueryableProcessor.filterFields(index, DotName.createSimple(DuplicateFilters.class)));
        assertTrue(error.getMessage().contains("obj.shared"));
    }

    private void assertRejected(Class<?> entity, Class<?> parent, Class<?> marker) throws Exception {
        var index = Index.of(entity, parent, marker);
        var combined = new CombinedIndexBuildItem(index, index);
        var error = assertThrows(IllegalStateException.class,
                () -> new QueryableProcessor().generateResources(combined, ignored -> {}, ignored -> {}));
        assertTrue(error.getMessage().contains("@QRs does not yet support reactive entities"));
    }
}
