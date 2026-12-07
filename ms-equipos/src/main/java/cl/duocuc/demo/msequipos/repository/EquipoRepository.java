package cl.duocuc.demo.msequipos.repository;

import cl.duocuc.demo.msequipos.entity.Equipo;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface EquipoRepository extends JpaRepository<Equipo, Long> {

    Optional<Equipo> findByNumeroSerie(String numeroSerie);

    boolean existsByNumeroSerie(String numeroSerie);

    List<Equipo> findByClienteId(String clienteId);

    List<Equipo> findByClienteIdAndInstalacionId(
            String clienteId,
            String instalacionId
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from Equipo e where e.id = :id")
    Optional<Equipo> buscarParaActualizarFoto(@Param("id") Long id);
}