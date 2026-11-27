package com.moagonggu.backend.repository;
import com.moagonggu.backend.domain.Category;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
public interface CategoryRepository extends JpaRepository<Category,String> {
    List<Category> findAllByOrderBySortOrderAscIdAsc();
    List<Category> findByParentId(String parentId);
}
