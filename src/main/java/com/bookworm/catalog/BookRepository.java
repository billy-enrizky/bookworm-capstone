package com.bookworm.catalog;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface BookRepository extends JpaRepository<Book, Long> {

    @Query("select b from Book b join fetch b.author where b.id = :id")
    Optional<Book> findWithAuthorById(@Param("id") Long id);

    @Query("select b from Book b join fetch b.author join fetch b.category where b.slug = :slug")
    Optional<Book> findBySlugWithDetails(@Param("slug") String slug);

    @Query("""
            select b from Book b join fetch b.author join fetch b.category
            where (:category is null or b.category.slug = :category)
              and (cast(:q as string) is null
                   or lower(b.title) like lower(concat('%', cast(:q as string), '%'))
                   or lower(b.author.name) like lower(concat('%', cast(:q as string), '%')))
              and (:language is null or b.language = :language)
              and (:format is null or b.format = :format)
              and (:minCents is null or b.priceCents >= :minCents)
              and (:maxCents is null or b.priceCents <= :maxCents)
            """)
    List<Book> search(@Param("category") String category,
                      @Param("q") String q,
                      @Param("language") String language,
                      @Param("format") String format,
                      @Param("minCents") Integer minCents,
                      @Param("maxCents") Integer maxCents,
                      Pageable pageable);

    @Query("select b from Book b join fetch b.author join fetch b.category where b.category.id = :categoryId and b.id <> :excludeId order by b.rating desc, b.salesCount desc")
    List<Book> findRelated(@Param("categoryId") Long categoryId, @Param("excludeId") Long excludeId, Pageable pageable);

    @Query("select b from Book b join fetch b.author join fetch b.category where b.bestseller = true order by b.salesCount desc, b.rating desc")
    List<Book> findBestsellers(Pageable pageable);

    @Query("select b from Book b join fetch b.author join fetch b.category where b.newLaunch = true order by b.publishedOn desc")
    List<Book> findNewLaunches(Pageable pageable);

    @Query("select b from Book b join fetch b.author join fetch b.category where b.featured = true order by b.rating desc, b.salesCount desc")
    List<Book> findFeatured(Pageable pageable);

    @Query(value = """
            select b.* from books b
            where b.category_id in (
                select distinct bought.category_id
                from order_items oi
                join orders o on o.id = oi.order_id
                join books bought on bought.id = oi.book_id
                where o.customer_id = :customerId and o.status in ('PAID','SHIPPED','DELIVERED')
            )
            and b.id not in (
                select oi2.book_id from order_items oi2 join orders o2 on o2.id = oi2.order_id
                where o2.customer_id = :customerId and o2.status in ('PAID','SHIPPED','DELIVERED')
            )
            order by b.rating desc, b.sales_count desc
            limit :limit
            """, nativeQuery = true)
    List<Book> recommendForCustomer(@Param("customerId") java.util.UUID customerId, @Param("limit") int limit);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from Book b where b.id in :ids order by b.id asc")
    List<Book> lockAllById(@Param("ids") Collection<Long> ids);

    @Query("select distinct b.language from Book b order by b.language")
    List<String> distinctLanguages();

    @Query("select distinct b.format from Book b order by b.format")
    List<String> distinctFormats();
}
