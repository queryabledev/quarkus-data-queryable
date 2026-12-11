package dev.queryable.example;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.contains;

import org.junit.jupiter.api.Test;

import dev.queryable.data.Q;
import dev.queryable.data.QLike;
import dev.queryable.data.QRs;
import io.quarkus.data.hibernate.RecordEntity;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.persistence.Access;
import jakarta.persistence.AccessType;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.MappedSuperclass;

@QuarkusTest
class InheritedFilterTest {
    @MappedSuperclass
    public static class FilterBase extends RecordEntity {
        @Q(name = "title", prefix = "")
        @QLike(prefix = "contains")
        public String name;
    }

    @Entity
    @QRs("/inherited-assets")
    public static class InheritedAsset extends FilterBase {
        @Q
        public int cost;
    }

    @Entity
    @QRs("/property-assets")
    @Access(AccessType.PROPERTY)
    public static class PropertyAsset {
        private Long id;
        @Q
        private String number;

        @Id
        @GeneratedValue
        public Long getId() {
            return id;
        }

        public void setId(Long id) {
            this.id = id;
        }

        public Integer getNumber() {
            return number == null ? null : Integer.valueOf(number);
        }

        public void setNumber(Integer number) {
            this.number = number == null ? null : number.toString();
        }
    }

    @Test
    void filtersByInheritedAndDeclaredFields() {
        int id = given().contentType("application/json").body("""
                {"name":"Inherited","cost":10}
                """).when().post("/inherited-assets").then().statusCode(201).extract().path("id");
        given().queryParam("title", "Inherited").queryParam("obj.cost", 10)
                .when().get("/inherited-assets").then().statusCode(200).body("name", contains("Inherited"));
        given().queryParam("contains.name", "herit")
                .when().get("/inherited-assets").then().statusCode(200).body("name", contains("Inherited"));
        given().when().delete("/inherited-assets/" + id).then().statusCode(204);
    }

    @Test
    void usesMappedPropertyTypeInsteadOfBackingFieldType() {
        int id = given().contentType("application/json").body("""
                {"number":42}
                """).when().post("/property-assets").then().statusCode(201).extract().path("id");
        given().queryParam("obj.number", "42").when().get("/property-assets").then()
                .statusCode(200).body("number", contains(42));
        given().queryParam("obj.number", "not-a-number").when().get("/property-assets").then()
                .statusCode(400);
        given().when().delete("/property-assets/" + id).then().statusCode(204);
    }
}
