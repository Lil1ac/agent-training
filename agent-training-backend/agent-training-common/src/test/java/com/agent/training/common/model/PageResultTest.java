package com.agent.training.common.model;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PageResultTest {

    @Test
    void mapTransformsItemsAndKeepsPaginationMetadata() {
        PageResult<Integer> page = new PageResult<>(List.of(1, 2, 3), 42, 2, 10);

        PageResult<String> mapped = page.map(item -> "item-" + item);

        assertThat(mapped.getItems()).containsExactly("item-1", "item-2", "item-3");
        assertThat(mapped.getTotal()).isEqualTo(42);
        assertThat(mapped.getPage()).isEqualTo(2);
        assertThat(mapped.getPageSize()).isEqualTo(10);
    }
}
