package pl.zsz.urlshortener.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import pl.zsz.urlshortener.model.ShortUrl;

import java.util.Optional;

public interface ShortUrlRepository extends JpaRepository<ShortUrl, Long> {

	Optional<ShortUrl> findByCode(String code);

	boolean existsByCode(String code);

	/**
	 * Atomically increments the click counter in the database (single UPDATE, no read-modify-write in Java).
	 * Bypasses the persistence context, so it is cleared afterwards to avoid reading a stale clickCount.
	 *
	 * @return number of updated rows: 1 if the code exists, 0 otherwise
	 */
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("update ShortUrl s set s.clickCount = s.clickCount + 1 where s.code = :code")
	int incrementClickCount(@Param("code") String code);

}
