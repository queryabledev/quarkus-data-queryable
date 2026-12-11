package dev.queryable.example;

import java.time.LocalDate;

import jakarta.persistence.Entity;

import dev.queryable.data.Q;
import dev.queryable.data.QLike;
import dev.queryable.data.QOrderBy;
import dev.queryable.data.QRs;
import io.quarkus.data.hibernate.RecordEntity;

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
