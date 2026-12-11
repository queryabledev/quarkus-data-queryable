package dev.queryable.example;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;

import org.junit.jupiter.api.Test;

import io.quarkus.test.junit.QuarkusTest;

@QuarkusTest
class RestrictionEndpointTest {
    @Test
    void equalityAndInComposeWithQuarkusOrdering() {
        given().queryParam("obj.active", "true").queryParam("in.name", "Alpha,Gamma")
                .queryParam("sort", "-name")
                .when().get("/assets").then().statusCode(200).body("name", contains("Gamma", "Alpha"));
    }

    @Test
    void inclusiveAndExclusiveDateRanges() {
        given().queryParam("erange.createdOn", "2026-01-01,2026-12-31").queryParam("sort", "name")
                .when().get("/assets").then().statusCode(200).body("name", contains("Alpha", "Beta", "Gamma"));
        given().queryParam("range.createdOn", "2026-01-01,2026-12-31")
                .when().get("/assets").then().statusCode(200).body("name", contains("Beta"));
    }

    @Test
    void noFiltersAndQuarkusPagination() {
        given().queryParam("sort", "name").when().get("/assets").then()
                .statusCode(200).body("name", contains("Alpha", "Beta", "Gamma"));
        given().queryParam("size", 1).queryParam("page", 2).queryParam("sort", "name")
                .when().get("/assets").then().statusCode(200).body("$", hasSize(1)).body("name", contains("Beta"));
        given().queryParam("obj.active", "true").queryParam("size", 1).queryParam("page", 2)
                .queryParam("sort", "name").when().get("/assets").then()
                .statusCode(200).body("name", contains("Gamma"));
    }

    @Test
    void numericAndListFilters() {
        given().queryParam("erange.cost", "10,20").queryParam("sort", "name")
                .when().get("/assets").then().statusCode(200).body("name", contains("Alpha", "Beta"));
        given().queryParam("in.cost", "10,30").queryParam("sort", "name")
                .when().get("/assets").then().statusCode(200).body("name", contains("Alpha", "Gamma"));
        given().queryParam("obj.name", "Beta").when().get("/assets").then()
                .statusCode(200).body("name", contains("Beta"));
    }

    @Test
    void dateTimeUuidAndDecimalFilters() {
        given().queryParam("range.createdAt", "2026-01-01T00:00:00,2026-12-31T23:59:59")
                .when().get("/assets").then().statusCode(200).body("name", contains("Beta"));
        given().queryParam("in.externalId",
                "00000000-0000-0000-0000-000000000001,00000000-0000-0000-0000-000000000003")
                .queryParam("sort", "name").when().get("/assets").then()
                .statusCode(200).body("name", contains("Alpha", "Gamma"));
        given().queryParam("erange.amount", "10.5,20.5").queryParam("sort", "name")
                .when().get("/assets").then().statusCode(200).body("name", contains("Alpha", "Beta"));
        given().queryParam("eq.amount", "20.5").when().get("/assets").then()
                .statusCode(200).body("name", contains("Beta"));
    }

    @Test
    void rejectsMalformedOrUnapprovedFilters() {
        given().queryParam("range.cost", "30,10").when().get("/assets").then().statusCode(400);
        given().queryParam("erange.createdOn", "invalid,2026-12-31").when().get("/assets").then().statusCode(400);
        given().queryParam("in.name", "Alpha,").when().get("/assets").then().statusCode(400);
        given().queryParam("erange.cost", "10").when().get("/assets").then().statusCode(400);
        given().queryParam("obj.cost", "not-a-number").when().get("/assets").then().statusCode(400);
        given().queryParam("obj.externalId", "bad-uuid").when().get("/assets").then().statusCode(400);
        given().queryParam("range.name", "A,Z").when().get("/assets").then().statusCode(400);
        given().queryParam("in.id", "1,2").when().get("/assets").then().statusCode(400);
        given().queryParam("obj.active", "yes").when().get("/assets").then().statusCode(400);
        given().queryParam("obj.cost", "10", "20").when().get("/assets").then().statusCode(400);
        given().queryParam("from.cost", "10").when().get("/assets").then().statusCode(400);
    }

    @Test
    void likeAndDefaultOrder() {
        given().when().get("/assets").then().statusCode(200).body("name", contains("Alpha", "Gamma", "Beta"));
        given().queryParam("like.name", "a").when().get("/assets").then()
                .statusCode(200).body("name", contains("Alpha", "Gamma", "Beta"));
        given().queryParam("like.name", "ALP").when().get("/assets").then()
                .statusCode(200).body("name", contains("Alpha"));
        given().queryParam("notlike.name", "A").when().get("/assets").then()
                .statusCode(200).body("$", hasSize(0));
        given().queryParam("nie.name", "false").queryParam("sort", "-name").when().get("/assets").then()
                .statusCode(200).body("name", contains("Gamma", "Beta", "Alpha"));
        given().queryParam("ie.name", "").when().get("/assets").then()
                .statusCode(200).body("$", hasSize(0));
        given().queryParam("contains.details", "lap").when().get("/assets").then()
                .statusCode(200).body("name", contains("Alpha"));
        given().queryParam("ie.details", "false").when().get("/assets").then()
                .statusCode(200).body("name", contains("Beta"));
        given().queryParam("nie.details", "false").when().get("/assets").then()
                .statusCode(200).body("name", contains("Alpha"));
    }

    @Test
    void generatedCrudWorksWithoutAUserRepository() {
        given().when().get("/widgets/count").then().statusCode(200).body(equalTo("0"));
        given().contentType("application/json").body("""
                {"id":"w-1","name":"First"}
                """).when().post("/widgets").then().statusCode(201).body("id", equalTo("w-1"));
        given().when().get("/widgets/w-1").then().statusCode(200).body("name", equalTo("First"));
        given().queryParam("obj.name", "First").when().get("/widgets").then()
                .statusCode(200).body("id", contains("w-1"));
        given().when().get("/widgets/count").then().statusCode(200).body(equalTo("1"));
        given().contentType("application/json").body("""
                {"name":"Updated"}
                """).when().put("/widgets/w-1").then().statusCode(200).body("id", equalTo("w-1"));
        given().when().get("/widgets/w-1").then().statusCode(200).body("name", equalTo("Updated"));
        given().contentType("application/json").body("""
                {"id":"other","name":"Invalid"}
                """).when().put("/widgets/w-1").then().statusCode(400);
        given().when().delete("/widgets/w-1").then().statusCode(204);
        given().when().get("/widgets/w-1").then().statusCode(404);
        given().when().delete("/widgets/w-1").then().statusCode(404);
        given().contentType("application/json").body("""
                {"name":"Missing"}
                """).when().put("/widgets/missing").then().statusCode(404);
    }

    @Test
    void generatedNumericIdsAreReturnedAndValidated() {
        int id = given().contentType("application/json").body("""
                {"name":"Generated"}
                """).when().post("/generated-widgets").then().statusCode(201)
                .extract().path("id");
        given().when().get("/generated-widgets/" + id).then().statusCode(200)
                .body("name", equalTo("Generated"));
        given().when().get("/generated-widgets/not-a-number").then().statusCode(400);
        given().when().delete("/generated-widgets/" + id).then().statusCode(204);
    }
}
