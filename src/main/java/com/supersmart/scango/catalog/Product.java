package com.supersmart.scango.catalog;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "product")
public class Product {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 14)
    private String barcode;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false)
    private String category;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ProductType type;

    /** 5-digit PLU code; only for WEIGHTED products. */
    @Column(length = 5)
    private String plu;

    protected Product() {
    }

    public Product(String barcode, String name, String category, ProductType type, String plu) {
        this.barcode = barcode;
        this.name = name;
        this.category = category;
        this.type = type;
        this.plu = plu;
    }

    public Long getId() {
        return id;
    }

    public String getBarcode() {
        return barcode;
    }

    public String getName() {
        return name;
    }

    public String getCategory() {
        return category;
    }

    public ProductType getType() {
        return type;
    }

    public String getPlu() {
        return plu;
    }
}
