package org.myweb.flowmat.mes.item;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface ItemRepository extends JpaRepository<Item, String> {

    List<Item> findAllByProjectIdOrderByItemCode(String projectId);

    boolean existsByProjectIdAndItemCode(String projectId, String itemCode);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from Item i where i.itemId = :itemId")
    Optional<Item> lock(String itemId);
}
