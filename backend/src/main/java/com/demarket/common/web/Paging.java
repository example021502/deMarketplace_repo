package com.demarket.common.web;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

/** Clamps client-supplied paging parameters so nobody can request unbounded pages. */
public final class Paging {

    public static final int MAX_SIZE = 50;

    private Paging() {}

    public static int size(int size) {
        return Math.min(Math.max(size, 1), MAX_SIZE);
    }

    public static int page(int page) {
        return Math.max(page, 0);
    }

    public static Pageable of(int page, int size) {
        return PageRequest.of(page(page), size(size));
    }

    public static Pageable of(int page, int size, Sort sort) {
        return PageRequest.of(page(page), size(size), sort);
    }
}
