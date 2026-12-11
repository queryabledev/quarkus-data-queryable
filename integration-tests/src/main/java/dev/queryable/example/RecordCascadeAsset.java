package dev.queryable.example;

import java.util.List;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToMany;

import dev.queryable.data.QRs;
import io.quarkus.data.hibernate.RecordEntity;

@Entity
@QRs("/record-cascade-assets")
public class RecordCascadeAsset extends RecordEntity {
    public String name;

    @OneToMany(cascade = CascadeType.PERSIST, fetch = FetchType.EAGER)
    @JoinColumn(name = "asset_id")
    public List<RecordCascadeChild> children;
}
