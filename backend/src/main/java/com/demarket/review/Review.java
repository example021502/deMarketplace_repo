package com.demarket.review;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "reviews")
@Getter
@Setter
@NoArgsConstructor
public class Review {

    public enum Status { VISIBLE, HIDDEN }

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    private UUID reviewerId;
    private UUID revieweeId;
    private UUID listingId;
    private int overallRating;
    private Integer communicationRating;
    private Integer accuracyRating;
    private Integer reliabilityRating;
    private String comment;

    @Enumerated(EnumType.STRING)
    private Status status = Status.VISIBLE;

    private Instant createdAt = Instant.now();
}
