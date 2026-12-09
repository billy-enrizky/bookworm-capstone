package com.bookworm.catalog;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "authors")
@Getter @Setter @NoArgsConstructor
public class Author {
    @Id
    private Long id;
    @Column(nullable = false, length = 120)
    private String name;
    @Column(nullable = false, columnDefinition = "text")
    private String bio;
    @Column(name = "photo_tone", nullable = false, length = 7)
    private String photoTone;
}
