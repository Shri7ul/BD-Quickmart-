package com.bdquickmart.modules.catalog;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProductKeywordRepository extends JpaRepository<ProductKeywordEntity, Long> {
    List<ProductKeywordEntity> findByProductId(Long productId);

    void deleteByProductId(Long productId);
}
