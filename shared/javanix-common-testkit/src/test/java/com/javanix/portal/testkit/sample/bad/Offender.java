package com.javanix.portal.testkit.sample.bad;

import java.time.LocalDate;
import org.springframework.data.jpa.repository.Query;

public class Offender {

    @Query(value = "select 1", nativeQuery = true)
    String nativeQuery() {
        return "x";
    }

    LocalDate today() {
        return LocalDate.now();
    }

    void shout() {
        System.out.println("no");
    }

    @jakarta.annotation.Resource
    Object fieldInjected;
}
