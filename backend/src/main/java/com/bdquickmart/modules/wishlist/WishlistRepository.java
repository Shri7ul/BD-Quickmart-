package com.bdquickmart.modules.wishlist;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WishlistRepository extends JpaRepository<WishlistEntity, Long> {

    Optional<WishlistEntity> findByPublicId(String publicId);

    Optional<WishlistEntity> findByUserIdAndProductId(Long userId, Long productId);

    List<WishlistEntity> findByUserIdOrderByCreatedAtDesc(Long userId);
}
