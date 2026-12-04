package com.javanix.portal.testkit.sample.good;

import java.time.Clock;
import java.time.Instant;
import org.springframework.data.jpa.repository.Query;

public record Square(double side) implements Shape {

    @Override
    public double area() {
        return side * side;
    }

    @Query("select s from Square s")
    Instant at(Clock clock) {
        return clock.instant();
    }
}
