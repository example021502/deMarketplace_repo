package com.demarket.category;

import com.demarket.common.audit.AuditService;
import com.demarket.common.exception.ApiException;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@Transactional
public class CategoryService {

    public record CategoryDto(Long id, Long parentId, String name, String description, String icon, int displayOrder,
                              boolean active, Set<Long> countryIds, List<CategoryDto> children) {}

    public record CategoryRequest(
            @NotBlank(message = "Category name is required") @Size(max = 100) String name,
            @Size(max = 300) String description,
            @Size(max = 50) String icon,
            Long parentId,
            Integer displayOrder,
            Set<Long> countryIds) {}

    private final CategoryRepository repository;
    private final AuditService audit;

    public CategoryService(CategoryRepository repository, AuditService audit) {
        this.repository = repository;
        this.audit = audit;
    }

    /** Active category tree visible in a country (null = all countries). */
    @Transactional(readOnly = true)
    @Cacheable(value = "categoryTree", key = "#countryId == null ? 'all' : #countryId")
    public List<CategoryDto> tree(Long countryId) {
        List<Category> all = repository.findAllByOrderByDisplayOrderAscCategoryNameAsc().stream()
                .filter(c -> c.isActive() && c.availableIn(countryId)).toList();
        return buildTree(all, false);
    }

    /** Full tree including inactive nodes (admin). */
    @Transactional(readOnly = true)
    public List<CategoryDto> adminTree() {
        return buildTree(repository.findAllByOrderByDisplayOrderAscCategoryNameAsc(), true);
    }

    @Transactional(readOnly = true)
    public CategoryDto get(Long id) {
        Category c = repository.findById(id).orElseThrow(() -> ApiException.notFound("Category not found."));
        return toDto(c, List.of());
    }

    /** The category and all of its active descendants (used to search a whole branch). */
    @Transactional(readOnly = true)
    public Set<Long> branchIds(Long categoryId) {
        List<Category> all = repository.findAll();
        Map<Long, List<Category>> byParent = all.stream().filter(c -> c.getParentCategoryId() != null)
                .collect(Collectors.groupingBy(Category::getParentCategoryId));
        Set<Long> out = new LinkedHashSet<>();
        Deque<Long> queue = new ArrayDeque<>(List.of(categoryId));
        while (!queue.isEmpty()) {
            Long id = queue.poll();
            if (out.add(id)) {
                byParent.getOrDefault(id, List.of()).stream().filter(Category::isActive).forEach(c -> queue.add(c.getId()));
            }
        }
        return out;
    }

    @Transactional(readOnly = true)
    public Map<Long, String> names(Collection<Long> ids) {
        if (ids.isEmpty()) return Map.of();
        return repository.findAllById(ids).stream().collect(Collectors.toMap(Category::getId, Category::getCategoryName));
    }

    /** Validates that a listing may be posted in this category for the country. */
    @Transactional(readOnly = true)
    public Category requireUsable(Long categoryId, Long countryId) {
        Category c = repository.findById(categoryId).orElseThrow(() -> ApiException.badRequest("INVALID_CATEGORY", "Unknown category."));
        if (!c.isActive() || !c.availableIn(countryId)) {
            throw ApiException.badRequest("CATEGORY_UNAVAILABLE", "This category is not available in the selected country.");
        }
        return c;
    }

    // ------------------------------------------------------------------ admin operations

    @CacheEvict(value = "categoryTree", allEntries = true)
    public CategoryDto create(UUID actor, CategoryRequest req) {
        Category c = new Category();
        apply(c, req);
        repository.save(c);
        audit.log(actor, "CATEGORY_CREATED", "Category", c.getId(), Map.of("name", c.getCategoryName()));
        return toDto(c, List.of());
    }

    @CacheEvict(value = "categoryTree", allEntries = true)
    public CategoryDto update(UUID actor, Long id, CategoryRequest req) {
        Category c = repository.findById(id).orElseThrow(() -> ApiException.notFound("Category not found."));
        if (req.parentId() != null && branchIds(id).contains(req.parentId())) {
            throw ApiException.badRequest("INVALID_PARENT", "A category cannot be moved under itself.");
        }
        apply(c, req);
        audit.log(actor, "CATEGORY_UPDATED", "Category", id);
        return toDto(c, List.of());
    }

    @CacheEvict(value = "categoryTree", allEntries = true)
    public void setActive(UUID actor, Long id, boolean active) {
        Category c = repository.findById(id).orElseThrow(() -> ApiException.notFound("Category not found."));
        c.setActive(active);
        audit.log(actor, active ? "CATEGORY_ACTIVATED" : "CATEGORY_DEACTIVATED", "Category", id);
    }

    @CacheEvict(value = "categoryTree", allEntries = true)
    public void reorder(UUID actor, List<Long> orderedIds) {
        Map<Long, Category> byId = repository.findAllById(orderedIds).stream().collect(Collectors.toMap(Category::getId, Function.identity()));
        for (int i = 0; i < orderedIds.size(); i++) {
            Category c = byId.get(orderedIds.get(i));
            if (c != null) c.setDisplayOrder(i + 1);
        }
        audit.log(actor, "CATEGORIES_REORDERED", "Category", null);
    }

    // ------------------------------------------------------------------ helpers

    private void apply(Category c, CategoryRequest req) {
        if (req.parentId() != null) {
            repository.findById(req.parentId()).orElseThrow(() -> ApiException.badRequest("INVALID_PARENT", "Parent category not found."));
        }
        c.setCategoryName(req.name().trim());
        c.setDescription(req.description());
        c.setIcon(req.icon());
        c.setParentCategoryId(req.parentId());
        if (req.displayOrder() != null) c.setDisplayOrder(req.displayOrder());
        c.setCountryIds(req.countryIds() == null ? new HashSet<>() : new HashSet<>(req.countryIds()));
    }

    private List<CategoryDto> buildTree(List<Category> categories, boolean includeInactive) {
        Map<Long, List<Category>> byParent = new HashMap<>();
        List<Category> roots = new ArrayList<>();
        Set<Long> present = categories.stream().map(Category::getId).collect(Collectors.toSet());
        for (Category c : categories) {
            if (c.getParentCategoryId() == null || !present.contains(c.getParentCategoryId())) {
                if (c.getParentCategoryId() == null) roots.add(c);
            } else {
                byParent.computeIfAbsent(c.getParentCategoryId(), k -> new ArrayList<>()).add(c);
            }
        }
        return roots.stream().map(r -> node(r, byParent)).toList();
    }

    private CategoryDto node(Category c, Map<Long, List<Category>> byParent) {
        List<CategoryDto> children = byParent.getOrDefault(c.getId(), List.of()).stream().map(ch -> node(ch, byParent)).toList();
        return toDto(c, children);
    }

    private static CategoryDto toDto(Category c, List<CategoryDto> children) {
        return new CategoryDto(c.getId(), c.getParentCategoryId(), c.getCategoryName(), c.getDescription(), c.getIcon(),
                c.getDisplayOrder(), c.isActive(), Set.copyOf(c.getCountryIds()), children);
    }
}
