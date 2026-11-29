package com.demarket.location;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** District / suburb. Maps the {@code locations} table. */
@Entity
@Table(name = "locations")
@Getter
@Setter
@NoArgsConstructor
public class Area {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long cityId;
    private String areaName;
    private Double latitude;
    private Double longitude;
}
