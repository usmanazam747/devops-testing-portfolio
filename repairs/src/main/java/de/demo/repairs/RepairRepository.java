package de.demo.repairs;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

interface RepairRepository extends JpaRepository<Repair, Long> {
    List<Repair> findAllByOrderById();

    List<Repair> findByReportedByOrderById(String username);
}
