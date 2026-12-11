package dev.queryable.example;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.contains;

import org.junit.jupiter.api.Test;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;

@QuarkusTest
@TestProfile(DevFixturesTest.DevProfile.class)
class DevFixturesTest {
    public static class DevProfile implements QuarkusTestProfile {
        @Override
        public String getConfigProfile() {
            return "dev";
        }
    }

    @Test
    void loadsDevelopmentFixturesAndAllowsNewRecords() {
        given().when().get("/record-assets").then().statusCode(200)
                .body("name", contains("Keyboard", "Laptop", "Monitor"));
        given().when().get("/assets").then().statusCode(200)
                .body("name", contains("Alpha", "Gamma", "Beta"));

        int id = given().contentType("application/json").body("""
                {"name":"Mouse","createdOn":"2026-07-01"}
                """).when().post("/record-assets").then().statusCode(201).extract().path("id");
        given().when().delete("/record-assets/" + id).then().statusCode(204);
    }
}
