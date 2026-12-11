package dev.queryable.example;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

import jakarta.persistence.Entity;

import io.quarkus.data.hibernate.ManagedEntity;
import dev.queryable.data.Q;
import dev.queryable.data.QLike;
import dev.queryable.data.QOrderBy;
import dev.queryable.data.QRs;

@Entity
@QRs("/assets")
@QOrderBy("active desc,name asc")
public class Asset extends ManagedEntity {
    @Q
    @QLike
    public String name;
    @QLike(prefix = "contains", name = "details")
    public String description;
    @Q
    public LocalDate createdOn;
    @Q
    public LocalDateTime createdAt;
    @Q
    public UUID externalId;
    @Q(prefix = "eq")
    public BigDecimal amount;
    @Q(name = "cost")
    public int price;
    @Q
    public boolean active;

}
