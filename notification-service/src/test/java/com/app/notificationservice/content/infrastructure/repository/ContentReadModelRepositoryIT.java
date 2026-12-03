package com.app.notificationservice.content.infrastructure.repository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;

import com.app.notificationservice.TestcontainersConfiguration;
import com.app.notificationservice.content.application.repository.CollabReadModelRepository;
import com.app.notificationservice.content.application.repository.CommentReadModelRepository;
import com.app.notificationservice.content.application.repository.PostReadModelRepository;
import com.app.notificationservice.content.domain.model.CollabReadModel;
import com.app.notificationservice.content.domain.model.CollabSnapshot;
import com.app.notificationservice.content.domain.model.CommentReadModel;
import com.app.notificationservice.content.domain.model.CommentSnapshot;
import com.app.notificationservice.content.domain.model.PostMedia;
import com.app.notificationservice.content.domain.model.PostReadModel;
import com.app.notificationservice.content.domain.model.PostSnapshot;
import com.app.notificationservice.shared.testutil.NotificationIntegrationSeeder;

import static org.assertj.core.api.Assertions.assertThat;

@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class ContentReadModelRepositoryIT {

    private static final UUID OWNER_ID = UUID.randomUUID();
    private static final Instant T1 = Instant.parse("2026-12-01T10:00:00Z");
    private static final Instant T2 = Instant.parse("2026-12-01T11:00:00Z");
    private static final Instant T3 = Instant.parse("2026-12-01T12:00:00Z");

    @Autowired
    private PostReadModelRepository postReadModelRepository;
    @Autowired
    private CommentReadModelRepository commentReadModelRepository;
    @Autowired
    private CollabReadModelRepository collabReadModelRepository;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private TransactionTemplate transactionTemplate;

    private NotificationIntegrationSeeder seeder;

    @BeforeEach
    void setUp() {
        seeder = new NotificationIntegrationSeeder(jdbcTemplate);
        seeder.reset();
    }

    @Test
    void shouldApplyANewerPostAndIgnoreAnOlderOne() {
        var postId = UUID.randomUUID();
        var media = List.of(new PostMedia("https://blob/1.jpg", null, "IMAGE", 0));

        var applied = inTransaction(() -> postReadModelRepository.upsert(
                PostSnapshot.of(postId, OWNER_ID, "new caption", media, T2)));
        var stale = inTransaction(() -> postReadModelRepository.upsert(
                PostSnapshot.of(postId, OWNER_ID, "old caption", List.of(), T1)));

        assertThat(applied).isTrue();
        assertThat(stale).isFalse();
        assertThat(seeder.row("posts", "post_id", postId))
                .containsEntry("caption", "new caption")
                .containsEntry("cover_thumbnail_url", "https://blob/1.jpg");
        assertThat(inTransaction(() -> postReadModelRepository.findById(postId)))
                .contains(new PostReadModel(postId, OWNER_ID, false));
    }

    @Test
    void shouldKeepADeletedPostDeletedAndStoreATombstoneForAnUnknownOne() {
        var postId = UUID.randomUUID();
        var unknownPostId = UUID.randomUUID();
        inTransaction(() -> postReadModelRepository.upsert(PostSnapshot.of(postId, OWNER_ID, "c", List.of(), T1)));
        inTransaction(() -> {
            postReadModelRepository.markDeleted(postId, OWNER_ID, T2);
            postReadModelRepository.markDeleted(unknownPostId, OWNER_ID, T2);
            return null;
        });

        var applied = inTransaction(() -> postReadModelRepository.upsert(
                PostSnapshot.of(postId, OWNER_ID, "late update", List.of(), T3)));

        assertThat(applied).isFalse();
        assertThat(inTransaction(() -> postReadModelRepository.findById(postId)))
                .contains(new PostReadModel(postId, OWNER_ID, true));
        assertThat(inTransaction(() -> postReadModelRepository.findById(unknownPostId)))
                .contains(new PostReadModel(unknownPostId, OWNER_ID, true));
    }

    @Test
    void shouldUpsertATopLevelCommentAndApplyOnlyNewerEdits() {
        var commentId = UUID.randomUUID();
        var postId = UUID.randomUUID();

        inTransaction(() -> commentReadModelRepository.upsert(
                CommentSnapshot.of(commentId, postId, OWNER_ID, null, "first", T1)));
        inTransaction(() -> commentReadModelRepository.upsert(
                CommentSnapshot.of(commentId, postId, OWNER_ID, null, "edited", T3)));
        var stale = inTransaction(() -> commentReadModelRepository.upsert(
                CommentSnapshot.of(commentId, postId, OWNER_ID, null, "stale edit", T2)));

        assertThat(stale).isFalse();
        assertThat(seeder.row("comments", "comment_id", commentId))
                .containsEntry("preview", "edited")
                .containsEntry("reply_to", null);
        assertThat(inTransaction(() -> commentReadModelRepository.findById(commentId)))
                .contains(new CommentReadModel(commentId, postId, OWNER_ID, null, false));
    }

    @Test
    void shouldKeepADeletedCommentDeleted() {
        var commentId = UUID.randomUUID();
        var postId = UUID.randomUUID();
        var replyTo = UUID.randomUUID();
        inTransaction(() -> commentReadModelRepository.upsert(
                CommentSnapshot.of(commentId, postId, OWNER_ID, replyTo, "reply", T1)));
        inTransaction(() -> {
            commentReadModelRepository.markDeleted(commentId, postId, OWNER_ID, T2);
            return null;
        });

        var applied = inTransaction(() -> commentReadModelRepository.upsert(
                CommentSnapshot.of(commentId, postId, OWNER_ID, replyTo, "late edit", T3)));

        assertThat(applied).isFalse();
        assertThat(inTransaction(() -> commentReadModelRepository.findById(commentId)))
                .contains(new CommentReadModel(commentId, postId, OWNER_ID, replyTo, true));
    }

    @Test
    void shouldKeepTheCurrentCollabTitleAndATombstoneWithoutOwner() {
        var collabId = UUID.randomUUID();
        var deletedFirst = UUID.randomUUID();

        inTransaction(() -> collabReadModelRepository.upsert(
                new CollabSnapshot(collabId, OWNER_ID, "B2", "CLOSED", T2)));
        var stale = inTransaction(() -> collabReadModelRepository.upsert(
                new CollabSnapshot(collabId, OWNER_ID, "B1", "OPEN", T1)));
        inTransaction(() -> {
            collabReadModelRepository.markDeleted(deletedFirst, T1);
            return null;
        });
        var lateOpen = inTransaction(() -> collabReadModelRepository.upsert(
                new CollabSnapshot(deletedFirst, OWNER_ID, "late", "OPEN", T2)));

        assertThat(stale).isFalse();
        assertThat(seeder.row("collabs", "collab_id", collabId)).containsEntry("title", "B2");
        assertThat(lateOpen).isFalse();
        assertThat(inTransaction(() -> collabReadModelRepository.findById(deletedFirst)))
                .contains(new CollabReadModel(deletedFirst, null, true));
    }

    private <T> T inTransaction(Supplier<T> action) {
        return transactionTemplate.execute(status -> action.get());
    }
}
