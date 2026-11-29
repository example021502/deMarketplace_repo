package com.demarket.category;

import com.demarket.category.CategoryService.CategoryDto;
import com.demarket.common.security.AuthenticatedUser;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Public category browsing. The listings of a category are served by the search module: GET /categories/{id}/listings. */
@RestController
@RequestMapping("/api/v1/categories")
@Tag(name = "Categories")
public class CategoryController {

    private final CategoryService service;

    public CategoryController(CategoryService service) {
        this.service = service;
    }

    @GetMapping
    public List<CategoryDto> tree(@AuthenticationPrincipal AuthenticatedUser user, @RequestParam(required = false) Long countryId) {
        return service.tree(countryId);
    }

    @GetMapping("/{id}")
    public CategoryDto get(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable Long id) {
        return service.get(id);
    }
}
