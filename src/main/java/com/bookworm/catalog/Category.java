package com.bookworm.catalog;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "categories")
@Getter @Setter @NoArgsConstructor
public class Category {
    @Id
    private Long id;
    @Column(nullable = false, unique = true, length = 60)
    private String slug;
    @Column(nullable = false, length = 80)
    private String name;
    @Column(nullable = false)
    private int position;
}
