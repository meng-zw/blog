package com.blog.topic;

import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Page;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface TopicRepository extends JpaRepository<Topic, Long> {
    Optional<Topic> findByNormalizedName(String normalizedName);
    Optional<Topic> findBySlug(String slug);
    boolean existsBySlug(String slug);
    List<Topic> findAllByOrderBySortOrderAscIdAsc();

    @EntityGraph(attributePaths = {"coverMedia"})
    @Query(value = "select topic from Topic topic where (:status is null or topic.status = :status) "
            + "and (cast(:keyword as string) is null or lower(topic.name) like lower(concat('%', cast(:keyword as string), '%'))) "
            + "order by topic.sortOrder asc, topic.id asc",
            countQuery = "select count(topic) from Topic topic where (:status is null or topic.status = :status) "
                    + "and (cast(:keyword as string) is null or lower(topic.name) like lower(concat('%', cast(:keyword as string), '%')))")
    Page<Topic> findAdminPage(@Param("status") TopicStatus status, @Param("keyword") String keyword, Pageable pageable);

    @EntityGraph(attributePaths = {"coverMedia"})
    @Query(value = "select topic from Topic topic where topic.status = com.blog.topic.TopicStatus.PUBLISHED "
            + "order by topic.sortOrder asc, topic.id asc",
            countQuery = "select count(topic) from Topic topic "
                    + "where topic.status = com.blog.topic.TopicStatus.PUBLISHED")
    Page<Topic> findPublishedPage(Pageable pageable);

    @EntityGraph(attributePaths = {"coverMedia"})
    @Query("select topic from Topic topic where topic.status = :status order by topic.sortOrder asc, topic.id asc")
    List<Topic> findPublishedForHome(@Param("status") TopicStatus status, Pageable pageable);

    @Query("select topic.id as id, topic.slug as slug from Topic topic where topic.id > :afterId "
            + "and topic.status = com.blog.topic.TopicStatus.PUBLISHED order by topic.id asc")
    List<SitemapRow> findPublishedSitemapBatch(@Param("afterId") long afterId, Pageable pageable);

    interface SitemapRow {
        Long getId();
        String getSlug();
    }
}
