package dev.queryable.example;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;

import dev.queryable.data.Q;
import dev.queryable.data.QRs;

@Entity
@QRs("/widgets")
public class Widget {
    @Id
    public String id;

    @Q
    public String name;
}
