package dev.queryable.example;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;

import dev.queryable.data.Q;
import dev.queryable.data.QRs;
import io.quarkus.data.hibernate.RecordEntity;

@Entity
@QRs("/record-widgets")
public class RecordWidget implements RecordEntity.CustomId {
    @Id
    public String id;

    @Q
    public String name;
}
