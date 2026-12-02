package pl.zsz.urlshortener.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;

@Entity
@Table(name = "short_url")
public class ShortUrl {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "code", nullable = false, unique = true, length = 30, updatable = false)
	private String code;

	@Column(name = "original_url", nullable = false, length = 2048, updatable = false)
	private String originalUrl;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "expires_at")
	private Instant expiresAt;

	// Changed only by ShortUrlRepository#incrementClickCount. updatable = false keeps Hibernate's
	// dirty checking from overwriting concurrent increments with a stale in-memory value.
	@Column(name = "click_count", nullable = false, updatable = false)
	private long clickCount;

	protected ShortUrl() {
		// required by JPA
	}

	private ShortUrl(String code, String originalUrl, Instant createdAt, Instant expiresAt) {
		this.code = Objects.requireNonNull(code, "code");
		this.originalUrl = Objects.requireNonNull(originalUrl, "originalUrl");
		this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
		this.expiresAt = expiresAt;
		this.clickCount = 0;
	}

	public static ShortUrl create(String code, String originalUrl, Clock clock) {
		return create(code, originalUrl, null, clock);
	}

	/**
	 * @param expiresAt moment from which the link no longer redirects, or {@code null} for a link that never expires
	 */
	public static ShortUrl create(String code, String originalUrl, Instant expiresAt, Clock clock) {
		// PostgreSQL stores microseconds; truncating keeps the POST response equal to the persisted value.
		return new ShortUrl(code, originalUrl, Instant.now(clock).truncatedTo(ChronoUnit.MICROS),
				expiresAt == null ? null : expiresAt.truncatedTo(ChronoUnit.MICROS));
	}

	/**
	 * A link is expired from the instant {@code expiresAt} on (inclusive), the mirror of "must be in the future".
	 */
	public boolean isExpiredAt(Instant now) {
		return expiresAt != null && !now.isBefore(expiresAt);
	}

	public Long getId() {
		return id;
	}

	public String getCode() {
		return code;
	}

	public String getOriginalUrl() {
		return originalUrl;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public Instant getExpiresAt() {
		return expiresAt;
	}

	public long getClickCount() {
		return clickCount;
	}

	// Based on the immutable business key, not on the IDENTITY id (which is null before persist).
	@Override
	public boolean equals(Object o) {
		if (this == o) {
			return true;
		}
		if (!(o instanceof ShortUrl other)) {
			return false;
		}
		return code != null && code.equals(other.getCode());
	}

	@Override
	public int hashCode() {
		return Objects.hashCode(code);
	}

	@Override
	public String toString() {
		return "ShortUrl{id=" + id + ", code='" + code + "', createdAt=" + createdAt + ", expiresAt=" + expiresAt + ", clickCount=" + clickCount + "}";
	}

}
