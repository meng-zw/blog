package com.blog.support;

import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.assertj.core.api.Assertions.assertThat;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FlywayMigrationTest extends PostgresIntegrationTest {
    @Autowired DataSource dataSource;

    @Test
    void initializesOnlyOnce() {
        var flyway = Flyway.configure().dataSource(dataSource).load();
        assertThat(flyway.info().current()).isNull();

        var result = flyway.migrate();
        assertThat(result.success).isTrue();
        assertThat(result.migrationsExecuted).isEqualTo(1);
        assertThat(result.targetSchemaVersion).isEqualTo("1");
        assertThat(flyway.migrate().migrationsExecuted).isZero();
        var jdbc = new JdbcTemplate(dataSource);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM site_profile", Integer.class)).isOne();
    }

    @Test
    void permitsExactlyOneEnabledAdministrator() {
        Flyway.configure().dataSource(dataSource).load().migrate();
        var jdbc = new JdbcTemplate(dataSource);
        String insert = "INSERT INTO admin_account (username, password_hash, display_name, enabled) VALUES (?, 'hash', 'Owner', ?)";
        jdbc.update(insert, "first", true);
        jdbc.update(insert, "disabled", false);
        assertThatThrownBy(() -> jdbc.update(insert, "second", true))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void distinguishesFullMultibyteMediaLocations() {
        Flyway.configure().dataSource(dataSource).load().migrate();
        var jdbc = new JdbcTemplate(dataSource);
        String insert = """
                INSERT INTO media_asset (provider, bucket, storage_key, status, purpose,
                    original_filename, content_type, byte_size, created_at, updated_at)
                VALUES ('R2', ?, ?, 'READY', 'INLINE_IMAGE', 'photo.png', 'image/png', 42,
                    CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                """;
        String bucket = "图".repeat(254);
        String key = "🌄".repeat(500);
        jdbc.update(insert, bucket + "甲", key);
        jdbc.update(insert, bucket + "乙", key);
        assertThatThrownBy(() -> jdbc.update(insert, bucket + "甲", key))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void createsOneEncryptedCloudreveConnectionRecord() {
        var flyway = Flyway.configure().dataSource(dataSource).load();
        assertThat(flyway.migrate().success).isTrue();
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);

        assertThat(jdbc.queryForList("""
                SELECT column_name
                FROM information_schema.columns
                WHERE table_schema = current_schema() AND table_name = 'cloudreve_connection'
                """).stream().map(row -> row.get("column_name")))
                .contains("singleton_key", "access_token_ciphertext", "access_token_nonce", "access_token_expires_at",
                        "refresh_token_ciphertext", "refresh_token_nonce", "refresh_token_expires_at", "granted_scopes",
                        "status", "refresh_claim_token", "refresh_claimed_at", "authorization_generation",
                        "version", "created_at", "updated_at")
                .doesNotContain("client_secret", "token_encryption_key");

        jdbc.update("""
                INSERT INTO cloudreve_connection
                    (singleton_key, access_token_ciphertext, access_token_nonce, refresh_token_ciphertext,
                     refresh_token_nonce, status)
                VALUES (1, decode('0102', 'hex'), decode('0102030405060708090A0B0C', 'hex'), decode('0304', 'hex'), decode('0D0E0F101112131415161718', 'hex'), 'CONNECTED')
                """);

        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO cloudreve_connection (singleton_key, status)
                VALUES (1, 'DISCONNECTED')
                """)).isInstanceOf(DataIntegrityViolationException.class);

        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO cloudreve_connection (singleton_key, status)
                VALUES (2, 'DISCONNECTED')
                """)).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void supportsDurableDeletingStateAndItsRetryIndex() {
        var flyway = Flyway.configure().dataSource(dataSource).load();
        assertThat(flyway.migrate().success).isTrue();
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        jdbc.update("""
                INSERT INTO media_asset
                    (provider, bucket, storage_key, status, purpose, original_filename, content_type, byte_size,
                     created_at, updated_at)
                VALUES ('LOCAL', '', 'inline-images/deleting.png', 'DELETING', 'INLINE_IMAGE',
                        'deleting.png', 'image/png', 42, CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6))
                """);

        assertThat(jdbc.queryForObject("SELECT status FROM media_asset WHERE storage_key = ?", String.class,
                "inline-images/deleting.png")).isEqualTo("DELETING");
        assertThat(jdbc.queryForList("SELECT indexname FROM pg_indexes WHERE schemaname = current_schema() AND indexname = 'idx_media_asset_status_id'"))
                .isNotEmpty();
    }

    @Test
    void articleMediaReferencesCascadeWithArticlesButKeepMediaAssetsProtected() {
        var flyway = Flyway.configure().dataSource(dataSource).load();
        assertThat(flyway.migrate().success).isTrue();
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        jdbc.update("""
                INSERT INTO media_asset
                    (provider, bucket, storage_key, status, purpose, original_filename, content_type, byte_size,
                     created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6))
                """, "LOCAL", "", "inline-images/example.png", "READY", "INLINE_IMAGE", "example.png", "image/png", 42L);
        Long mediaId = jdbc.queryForObject("SELECT id FROM media_asset WHERE storage_key = ?", Long.class,
                "inline-images/example.png");
        jdbc.update("""
                INSERT INTO article (slug, title, summary, markdown_content, content_type, status)
                VALUES (?, ?, ?, ?, ?, ?)
                """, "media-reference", "Media reference", "Summary", "body", "ARTICLE", "DRAFT");
        Long articleId = jdbc.queryForObject("SELECT id FROM article WHERE slug = ?", Long.class, "media-reference");
        jdbc.update("""
                INSERT INTO article_media (article_id, media_id, role, sort_order)
                VALUES (?, ?, ?, ?)
                """, articleId, mediaId, "INLINE", null);

        assertThatThrownBy(() -> jdbc.update("DELETE FROM media_asset WHERE id = ?", mediaId))
                .isInstanceOf(DataIntegrityViolationException.class);
        jdbc.update("DELETE FROM article WHERE id = ?", articleId);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM article_media WHERE media_id = ?", Integer.class, mediaId))
                .isZero();
    }

    @Test
    void toolMediaReferencesCascadeWithToolsButKeepMediaAssetsProtected() {
        var flyway = Flyway.configure().dataSource(dataSource).load();
        assertThat(flyway.migrate().success).isTrue();
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        jdbc.update("""
                INSERT INTO media_asset
                    (provider, bucket, storage_key, status, purpose, original_filename, content_type, byte_size,
                     created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6))
                """, "LOCAL", "", "inline-images/tool-example.png", "READY", "INLINE_IMAGE", "tool-example.png",
                "image/png", 42L);
        Long mediaId = jdbc.queryForObject("SELECT id FROM media_asset WHERE storage_key = ?", Long.class,
                "inline-images/tool-example.png");
        jdbc.update("""
                INSERT INTO tool (slug, name, summary, description_markdown, official_url, status, featured, sort_order)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """, "tool-media-reference", "Tool media reference", "Summary", "body", "https://example.com", "DRAFT", false, 0);
        Long toolId = jdbc.queryForObject("SELECT id FROM tool WHERE slug = ?", Long.class, "tool-media-reference");
        jdbc.update("INSERT INTO tool_media (tool_id, media_id, sort_order) VALUES (?, ?, ?)", toolId, mediaId, 0);

        assertThatThrownBy(() -> jdbc.update("DELETE FROM media_asset WHERE id = ?", mediaId))
                .isInstanceOf(DataIntegrityViolationException.class);
        jdbc.update("DELETE FROM tool WHERE id = ?", toolId);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM tool_media WHERE media_id = ?", Integer.class, mediaId))
                .isZero();
    }

    @BeforeEach
    void resetDatabase() {
        Flyway.configure().dataSource(dataSource).cleanDisabled(false).load().clean();
    }

}
