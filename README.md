# Quarkus Data Queryable (archived idea)

Experimental prototype for Quarkus 4.0.2. It builds Jakarta Data
`Restriction<T>` objects from request parameters, generates REST CRUD endpoints,
and uses Quarkus Data's existing REST support for `PageRequest` and `Order`.

## Usage

Annotate the entity fields that may be filtered. For example, the integration
application's [`Asset`](integration-tests/src/main/java/dev/queryable/example/Asset.java)
includes these fields:

```java
import java.time.LocalDate;
import jakarta.persistence.Entity;

import dev.queryable.data.Q;
import dev.queryable.data.QLike;
import dev.queryable.data.QOrderBy;
import dev.queryable.data.QRs;
import io.quarkus.data.hibernate.ManagedEntity;

@Entity
@QRs("/assets")
@QOrderBy("active desc,name asc")
public class Asset extends ManagedEntity {
    @Q
    @QLike
    public String name;

    @Q
    public boolean active;

    @Q
    public LocalDate createdOn;

    // Other fields omitted.
}
```

No application repository or REST resource is required. Add the extension,
a JDBC driver and datasource configuration. The extension generates:

| Method | Path | Behavior |
| --- | --- | --- |
| GET | `/assets` | Filtered, paginated collection |
| GET | `/assets/count` | Total number of entities, without filters |
| GET | `/assets/{id}` | Entity, or 404 |
| POST | `/assets` | Create; returns 201 and the entity |
| PUT | `/assets/{id}` | Update; returns 404 if absent and 400 for a conflicting body ID |
| DELETE | `/assets/{id}` | Delete; returns 204, or 404 if absent |

`@QOrderBy` applies when the request has no `sort` parameter; Quarkus Data's
`?sort=` replaces the entire default order. Quarkus binds pagination parameters
such as `page` and `size`. The list returns a JSON array, not a Jakarta Data
`Page`; use `/count` for the unfiltered total.

With the initial [test fixtures](integration-tests/src/main/resources/fixtures.sql),
these requests return the indicated names:

| Request | Names returned |
| --- | --- |
| `GET /assets?obj.name=Alpha` | Alpha |
| `GET /assets?like.name=alp` | Alpha |
| `GET /assets?erange.createdOn=2026-01-01,2026-12-31&sort=name` | Alpha, Beta, Gamma |
| `GET /assets?range.createdOn=2026-01-01,2026-12-31&sort=-name&page=1&size=1` | Beta |

### Session models

The generated endpoints support both blocking models:

| Entity | Session | ID |
| --- | --- | --- |
| `ManagedEntity` or a plain `@Entity` | Stateful | Default `Long` or a supported custom ID |
| `RecordEntity` or `RecordEntity.CustomId` | Stateless | Default `Long` or a supported custom ID |

For example, the integration application's
[`RecordAsset`](integration-tests/src/main/java/dev/queryable/example/RecordAsset.java)
uses a stateless session:

```java
@Entity
@QRs("/record-assets")
@QOrderBy("name asc")
public class RecordAsset extends RecordEntity {
    @Q
    @QLike
    public String name;

    @Q
    public LocalDate createdOn;
}
```

For a custom identifier, an entity can implement `RecordEntity.CustomId` and
declare its own `@Id`, or extend a `WithId` variant. Record operations use
`insert`, explicit `update`, and `delete` with a `StatelessSession`. There is
no automatic dirty checking, cascading, or lazy association loading. Fetch
associations explicitly in the application instead of relying on generated
endpoints to initialize them.

Reactive managed and reactive record models are **not supported**; applying
`@QRs` to either fails the build rather than silently using blocking operations.

## Prototype scope

These are **new, separate annotations**, not a dependency on or a complete
implementation of Quarkus Queryable:

* `@Q` supports equality (`obj.field`) and inclusive `erange` / exclusive
  `range` for numeric and temporal fields. This prototype also supports
  `in.field` on `@Q`; original Queryable uses `@QList` for lists.
* `@QLike` supports case-insensitive `like` / `notlike` substring matching and
  presence-based `ie` / `nie` empty-string checks. SQL LIKE wildcards apply.
* Both field annotations support `name` and `prefix`. `name` changes all
  operators for that field; `prefix` changes only equality or positive LIKE.
* `@QOrderBy` provides default ordering.

`condition`, `options`, class-level `@Q`, other comparison operators and OR
are not implemented. Unsupported standard comparison/OR prefixes return HTTP
400. Known filter prefixes for unannotated fields also return HTTP 400; other
unrecognized parameters are ignored. Filters combine with AND. Empty list
values, repeated parameters, invalid values and reversed bounds return 400.
Only explicitly annotated fields can be filtered; filtering is not an
authorization mechanism.

Supported `@Q` field types are `String`, `int`/`Integer`, `long`/`Long`,
`BigDecimal`, `boolean`/`Boolean`, `LocalDate`, `LocalDateTime`, and `UUID`.
Date and date-time values use ISO local formats. Values are trimmed; commas
separate list and range values. Other limitations include no nested paths or
custom predicates. `@QRs` requires a single identifier of type `String`,
`Long`, `Integer`, or `UUID`. Composite IDs are not supported. Updates with a
missing body ID populate it from the path; property-based ID access requires a
setter. It uses the default persistence unit; multiple persistence units and
native-image compatibility have not been verified.

The generated resource uses a managed or stateless Quarkus Data repository
adapter for CRUD. Dynamic search applies Jakarta Data restrictions with
Hibernate's adapter, as in Hibernate's generated repository implementations. This
prototype currently uses experimental/internal Quarkus Data and Hibernate
APIs and does not generate an application repository.

Filter annotations and their parameter names are discovered at build time,
including on inherited fields; duplicate parameter mappings fail the build.
Hibernate's JPA metamodel is resolved and validated once per extractor at
runtime, so the mapped attribute type remains authoritative for property access
and other JPA mappings.

## Security considerations

This is an experimental prototype, not a production-ready security solution.
Generated CRUD endpoints have no authorization rules by default. Restrict access
to every endpoint and enforce row-level and tenant authorization on the server:
optional client filters and the unfiltered `/count` endpoint are not access
controls.

The prototype accepts filters only for fields annotated with `@Q` or `@QLike`,
but this does not restrict which fields can be requested for sorting. Filtering,
sorting and pagination can reveal information or trigger expensive queries.
There are no explicit prototype-level limits on page size or `IN` list length.
SQL `LIKE` wildcards in user input are interpreted as patterns.

In the tested Quarkus 4.0.2 / Hibernate ORM 8.0.0.CR2 configuration, Hibernate's
Jakarta Data restriction adapter renders filter values as SQL literals in the
generated query rather than JDBC bind parameters. This is an implementation
detail of the tested adapter, not an inherent requirement of `Restriction`.
Hibernate handles literal rendering; the prototype does not concatenate input
into SQL itself. The SQL observed with H2 escaped quotes, but correct rendering
must not be assumed for every database, dialect or configuration.

The [integration test](integration-tests/src/test/java/dev/queryable/example/RestrictionEndpointTest.java)
includes focused SQL injection probes using quotes, `OR 1=1` and SQL comments
in equality, `LIKE` and `IN` filters, consistent with the detection techniques
described in the [OWASP Web Security Testing Guide](https://owasp.org/www-project-web-security-testing-guide/v42/4-Web_Application_Security_Testing/07-Input_Validation_Testing/05-Testing_for_SQL_Injection).
These probes did not reveal SQL injection on H2; they are not an exhaustive
security assessment and do not establish safety on other databases. OWASP
recommends [parameterized queries](https://cheatsheetseries.owasp.org/cheatsheets/SQL_Injection_Prevention_Cheat_Sheet.html)
for untrusted values and allow-lists for dynamic query structure.

Further tests suggested by the OWASP guide, **not yet run**, include boolean
conditions, comments, and non-numeric values. With the existing fixtures, the
expected results for `/assets` are:

| Parameter | Value | Expected result |
| --- | --- | --- |
| `obj.name` | `Alpha' AND '1'='1` | No results |
| `obj.name` | `Alpha' AND '1'='2` | No results |
| `obj.name` | `Alpha' /*` | No results; no SQL error |
| `obj.name` | `O'Reilly` | No results; no SQL error (quotes are valid input) |
| `obj.cost` | `10 OR 1=1` | HTTP 400; not a number |

For example, `curl` URL-encodes the query parameter:

```sh
curl -G 'http://localhost:8080/assets' \
  --data-urlencode "obj.name=Alpha' AND '1'='1"
```

Similar tests can target `like.name` and `in.name`, with expectations adjusted
for their semantics: `%` and `_` are valid `LIKE` wildcards. Repeat testing
against each database and configuration intended for use, not only H2.

## Test

```sh
mvn clean verify
```

The integration application uses H2 and tests generated CRUD endpoints,
restrictions, default and requested ordering, and pagination.

Its entities are:

| Entity | Route | Test coverage |
| --- | --- | --- |
| [`Asset`](integration-tests/src/main/java/dev/queryable/example/Asset.java) | `/assets` | Filters, ordering and pagination |
| [`Widget`](integration-tests/src/main/java/dev/queryable/example/Widget.java) | `/widgets` | CRUD with a custom string ID |
| [`GeneratedWidget`](integration-tests/src/main/java/dev/queryable/example/GeneratedWidget.java) | `/generated-widgets` | Generated numeric ID |
| [`RecordAsset`](integration-tests/src/main/java/dev/queryable/example/RecordAsset.java) | `/record-assets` | Stateless CRUD, filters and pagination |
| [`RecordWidget`](integration-tests/src/main/java/dev/queryable/example/RecordWidget.java) | `/record-widgets` | Stateless CRUD with a custom string ID |
| [`RecordCustomIdAsset`](integration-tests/src/main/java/dev/queryable/example/RecordCustomIdAsset.java) | `/record-custom-id-assets` | Stateless CRUD with a generated string ID |
| [`RecordCascadeAsset`](integration-tests/src/main/java/dev/queryable/example/RecordCascadeAsset.java) | `/record-cascade-assets` | Stateless inserts without cascading |
| [`RecordCascadeChild`](integration-tests/src/main/java/dev/queryable/example/RecordCascadeChild.java) | None | Child used by the cascade test |

[`fixtures.sql`](integration-tests/src/main/resources/fixtures.sql) preloads
the `Asset` records Alpha, Beta and Gamma. In dev mode,
[`dev-fixtures.sql`](integration-tests/src/main/resources/dev-fixtures.sql)
also preloads `RecordAsset` records Keyboard, Laptop and Monitor. The regular
tests create their own `RecordAsset` records instead.

For example, in dev mode `GET /record-assets?like.name=lap` returns Laptop.
The other entity tables start empty and are populated by the tests or API calls.
