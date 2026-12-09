package com.bookworm.catalog;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface CategoryRepository extends JpaRepository<Category, Long> {
    List<Category> findAllByOrderByPositionAsc();

    @Query(value = """
            select c.id, c.slug, c.name, count(b.id) as book_count
            from categories c left join books b on b.category_id = c.id
            group by c.id, c.slug, c.name, c.position
            order by c.position
            """, nativeQuery = true)
    List<Object[]> findWithCounts();
}
