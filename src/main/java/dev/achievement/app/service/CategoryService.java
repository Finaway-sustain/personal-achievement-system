package dev.achievement.app.service;

import dev.achievement.app.data.AchievementRepository;
import dev.achievement.app.data.CategoryRepository;
import dev.achievement.app.data.Database;
import dev.achievement.app.domain.Category;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

public final class CategoryService {
    private final Database database;
    private final CategoryRepository categories;
    private final AchievementRepository achievements;
    private final Clock clock;

    public CategoryService(Database database, CategoryRepository categories,
                           AchievementRepository achievements, Clock clock) {
        this.database = database;
        this.categories = categories;
        this.achievements = achievements;
        this.clock = clock;
    }

    public List<Category> listCategories() {
        return categories.findAll();
    }

    public Optional<Category> findCategory(long id) {
        return categories.findById(id);
    }

    public Category createCategory(String name, String description) {
        String normalizedName = validateName(name);
        String normalizedDescription = validateDescription(description);
        if (categories.existsByName(normalizedName)) {
            throw new ValidationException("已经存在同名分类：" + normalizedName);
        }
        Instant now = clock.instant();
        long id = categories.insert(normalizedName, normalizedDescription, categories.nextSortOrder(), now);
        return categories.findById(id)
                .orElseThrow(() -> new IllegalStateException("创建分类后无法读取: " + id));
    }

    public Category createCategory(String name, String description, List<AchievementAi.Suggestion> suggestions) {
        if (suggestions.isEmpty()) return createCategory(name, description);
        var created = new Category[1];
        database.inTransaction(() -> {
            created[0] = createCategory(name, description);
            Instant now = clock.instant();
            for (var suggestion : suggestions) {
                achievements.insert(created[0].id(), suggestion.title(), suggestion.description(),
                        suggestion.rarity(), false, false, now);
            }
        });
        return created[0];
    }

    public Category renameCategory(long id, String name, String description) {
        Category existing = categories.findById(id)
                .orElseThrow(() -> new ValidationException("分类不存在"));
        if (existing.system()) {
            throw new ValidationException("“未分类”是系统分类，不能重命名");
        }
        String normalizedName = validateName(name);
        String normalizedDescription = validateDescription(description);
        if (categories.existsByNameExcept(normalizedName, id)) {
            throw new ValidationException("已经存在同名分类：" + normalizedName);
        }
        int changed = categories.update(id, normalizedName, normalizedDescription, clock.instant());
        if (changed != 1) {
            throw new ValidationException("分类不存在或无法修改");
        }
        return categories.findById(id)
                .orElseThrow(() -> new IllegalStateException("更新分类后无法读取: " + id));
    }

    /**
     * Deletes a category without deleting any achievement. All achievements in
     * the category move to the protected system category “未分类”. The move and
     * delete are one database transaction.
     *
     * @return number of achievements moved to “未分类”
     */
    public int deleteCategory(long id) {
        Category existing = categories.findById(id)
                .orElseThrow(() -> new ValidationException("分类不存在"));
        if (existing.system()) {
            throw new ValidationException("“未分类”是系统分类，不能删除");
        }
        Category fallback = categories.findSystemFallback()
                .orElseThrow(() -> new ValidationException("缺少系统分类“未分类”"));
        Instant now = clock.instant();
        int[] moved = new int[1];
        database.inTransaction(() -> {
            moved[0] = achievements.moveCategory(id, fallback.id(), now);
            int deleted = categories.delete(id);
            if (deleted != 1) {
                throw new ValidationException("删除分类失败");
            }
        });
        return moved[0];
    }

    private static String validateName(String input) {
        String name = input == null ? "" : input.trim();
        if (name.isEmpty()) {
            throw new ValidationException("分类名称不能为空");
        }
        if (name.length() > 40) {
            throw new ValidationException("分类名称不能超过 40 个字符");
        }
        return name;
    }

    private static String validateDescription(String input) {
        String description = input == null ? "" : input.trim();
        if (description.length() > 200) {
            throw new ValidationException("分类说明不能超过 200 个字符");
        }
        return description;
    }
}
