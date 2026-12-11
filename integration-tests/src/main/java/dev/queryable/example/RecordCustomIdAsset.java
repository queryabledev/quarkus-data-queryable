package dev.queryable.example;

import jakarta.persistence.Entity;

import dev.queryable.data.QRs;
import io.quarkus.data.hibernate.RecordEntity;
import io.quarkus.data.hibernate.WithId;

@Entity
@QRs("/record-custom-id-assets")
public class RecordCustomIdAsset extends WithId.AutoString implements RecordEntity.CustomId {
    public String name;
}
