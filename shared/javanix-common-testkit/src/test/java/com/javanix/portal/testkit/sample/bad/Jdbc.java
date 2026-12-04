package com.javanix.portal.testkit.sample.bad;

public class Jdbc {

    Object entityManagerLike(jakarta.persistence.EntityManager em) {
        return em.createNativeQuery("select 1");
    }
}
