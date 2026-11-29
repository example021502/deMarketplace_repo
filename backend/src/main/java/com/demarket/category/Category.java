package com.demarket.category;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.HashSet;
import java.util.Set;

@Entity
@Table(name = "categories")
@Getter
@Setter
@NoArgsConstructor
public class Category {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long parentCategoryId;
    private String categoryName;
    private String description;
    private String icon;
    private int displayOrder;

    @Column(name = "is_active")
    private boolean active = true;

    /** Empty = available in every country. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "category_countries", joinColumns = @JoinColumn(name = "category_id"))
    @Column(name = "country_id")
    private Set<Long> countryIds = new HashSet<>();

    public boolean availableIn(Long countryId) {
        return countryId == null || countryIds.isEmpty() || countryIds.contains(countryId);
    }
}
