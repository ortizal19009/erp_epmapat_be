package com.epmapat.erp_epmapat.repositorio;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Date;
import java.util.List;
import java.util.Optional;

import javax.transaction.Transactional;

import com.epmapat.erp_epmapat.interfaces.*;

import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.epmapat.erp_epmapat.modelo.Facturas;

@Repository
public interface FacturasR extends JpaRepository<Facturas, Long> {
    // Se permite ?nicamente el consumo de la ?ltima emisi?n abierta; convenios y otras deudas bloquean.
    @Query(value = """
        SELECT COUNT(*) FROM facturas f
        WHERE f.idabonado = ?1 AND f.totaltarifa > 0
          AND f.fechaeliminacion IS NULL AND f.fechaanulacion IS NULL
          AND COALESCE(f.pagado, 0) = 0
          AND (((f.estado = 1 OR f.estado = 2) AND f.fechacobro IS NULL) OR f.estado = 3)
          -- Las facturas originales se sustituyen por las cuotas del convenio (modulo 27).
          AND (f.idmodulo = 27 OR (
              f.fechaconvenio IS NULL
              AND COALESCE(f.estadoconvenio, 0) <> 1
              AND COALESCE(f.conveniopago, 0) = 0
          ))
          AND NOT EXISTS (
              SELECT 1 FROM lecturas l
              WHERE l.idfactura = f.idfactura AND l.idabonado_abonados = f.idabonado
                AND f.idmodulo = 4
                AND f.fechaconvenio IS NULL
                AND COALESCE(f.estadoconvenio, 0) <> 1
                AND COALESCE(f.conveniopago, 0) = 0
                AND l.idemision = (
                    SELECT e.idemision FROM emisiones e
                    WHERE e.estado = 0 AND e.fechaanulacion IS NULL
                    ORDER BY e.emision DESC, e.idemision DESC LIMIT 1
                )
          )
        """, nativeQuery = true)
    long contarDeudasParaCambioTitularidad(Long idabonado);


	@Query(value = """
			SELECT
			  f.idabonado AS cuenta,
			  CAST(SUM(CASE WHEN f.idmodulo = 4
			                    AND f.fechaconvenio IS NULL
			                    AND COALESCE(f.estadoconvenio, 0) <> 1
			                    AND COALESCE(f.conveniopago, 0) = 0 THEN 1 ELSE 0 END) AS bigint) AS facturasConsumo,
			  COALESCE(SUM(CASE WHEN f.idmodulo = 4
			                    AND f.fechaconvenio IS NULL
			                    AND COALESCE(f.estadoconvenio, 0) <> 1
			                    AND COALESCE(f.conveniopago, 0) = 0 THEN f.totaltarifa ELSE 0 END), 0) AS valorConsumo,
			  CAST(SUM(CASE WHEN COALESCE(f.idmodulo, 0) <> 4
			                    AND COALESCE(f.idmodulo, 0) <> 27
			                    AND f.fechaconvenio IS NULL
			                    AND COALESCE(f.estadoconvenio, 0) <> 1
			                    AND COALESCE(f.conveniopago, 0) = 0 THEN 1 ELSE 0 END) AS bigint) AS facturasServicios,
			  COALESCE(SUM(CASE WHEN COALESCE(f.idmodulo, 0) <> 4
			                    AND COALESCE(f.idmodulo, 0) <> 27
			                    AND f.fechaconvenio IS NULL
			                    AND COALESCE(f.estadoconvenio, 0) <> 1
			                    AND COALESCE(f.conveniopago, 0) = 0 THEN f.totaltarifa ELSE 0 END), 0) AS valorServicios,
			  CAST(SUM(CASE WHEN f.idmodulo = 27 THEN 1 ELSE 0 END) AS bigint) AS facturasConvenios,
			  COALESCE(SUM(CASE WHEN f.idmodulo = 27 THEN f.totaltarifa ELSE 0 END), 0) AS valorConvenios,
			  CAST(COUNT(*) AS bigint) AS totalFacturasPendientes,
			  COALESCE(SUM(f.totaltarifa), 0) AS totalPendiente
			FROM facturas f
			WHERE f.idabonado IN (:cuentas)
			  AND f.totaltarifa > 0
			  AND f.fechaeliminacion IS NULL
			  AND f.fechaanulacion IS NULL
			  AND f.fechacobro IS NULL
			  AND COALESCE(f.pagado, 0) = 0
			  AND f.estado IN (1, 2, 3)
			  AND (f.idmodulo = 27 OR (
			    f.fechaconvenio IS NULL
			    AND COALESCE(f.estadoconvenio, 0) <> 1
			    AND COALESCE(f.conveniopago, 0) = 0
			  ))
			GROUP BY f.idabonado
			""", nativeQuery = true)
	List<ResumenPendientesCuenta> resumenPendientesPorCuentas(@Param("cuentas") List<Long> cuentas);

	@Query(value = """
			WITH pendientes AS (
			  SELECT
			    f.idfactura,
			    f.idabonado,
			    f.idmodulo,
			    COALESCE(SUM(ROUND(CAST(rf.cantidad * rf.valorunitario AS numeric), 2)), 0) AS capital,
			    COALESCE(MAX(t.interesapagar), 0) AS interes
			  FROM facturas f
			  JOIN rubroxfac rf ON rf.idfactura_facturas = f.idfactura
			    AND (rf.estado <> 0 OR rf.estado IS NULL)
			  LEFT JOIN tmpinteresxfac t ON t.idfactura = f.idfactura
			  WHERE f.idabonado IN (:cuentas)
			    AND f.idfactura NOT IN (:facturasExcluidas)
			    AND f.totaltarifa > 0
			    AND f.fechaeliminacion IS NULL
			    AND f.fechaanulacion IS NULL
			    AND f.fechacobro IS NULL
			    AND COALESCE(f.pagado, 0) = 0
			    AND f.estado IN (1, 2, 3)
			    AND (f.idmodulo = 27 OR (
			      f.fechaconvenio IS NULL
			      AND COALESCE(f.estadoconvenio, 0) <> 1
			      AND COALESCE(f.conveniopago, 0) = 0
			    ))
			  GROUP BY f.idfactura, f.idabonado, f.idmodulo
			)
			SELECT
			  idabonado AS cuenta,
			  CAST(SUM(CASE WHEN idmodulo = 4 THEN 1 ELSE 0 END) AS bigint) AS facturasConsumo,
			  COALESCE(SUM(CASE WHEN idmodulo = 4 THEN capital ELSE 0 END), 0) AS capitalConsumo,
			  COALESCE(SUM(CASE WHEN idmodulo = 4 THEN interes ELSE 0 END), 0) AS interesConsumo,
			  COALESCE(SUM(CASE WHEN idmodulo = 4 THEN capital + interes ELSE 0 END), 0) AS valorConsumo,
			  CAST(SUM(CASE WHEN COALESCE(idmodulo, 0) <> 4 AND COALESCE(idmodulo, 0) <> 27 THEN 1 ELSE 0 END) AS bigint) AS facturasServicios,
			  COALESCE(SUM(CASE WHEN COALESCE(idmodulo, 0) <> 4 AND COALESCE(idmodulo, 0) <> 27 THEN capital ELSE 0 END), 0) AS capitalServicios,
			  COALESCE(SUM(CASE WHEN COALESCE(idmodulo, 0) <> 4 AND COALESCE(idmodulo, 0) <> 27 THEN interes ELSE 0 END), 0) AS interesServicios,
			  COALESCE(SUM(CASE WHEN COALESCE(idmodulo, 0) <> 4 AND COALESCE(idmodulo, 0) <> 27 THEN capital + interes ELSE 0 END), 0) AS valorServicios,
			  CAST(SUM(CASE WHEN idmodulo = 27 THEN 1 ELSE 0 END) AS bigint) AS facturasConvenios,
			  COALESCE(SUM(CASE WHEN idmodulo = 27 THEN capital ELSE 0 END), 0) AS capitalConvenios,
			  COALESCE(SUM(CASE WHEN idmodulo = 27 THEN interes ELSE 0 END), 0) AS interesConvenios,
			  COALESCE(SUM(CASE WHEN idmodulo = 27 THEN capital + interes ELSE 0 END), 0) AS valorConvenios,
			  CAST(COUNT(*) AS bigint) AS totalFacturasPendientes,
			  COALESCE(SUM(interes), 0) AS totalIntereses,
			  COALESCE(SUM(capital + interes), 0) AS totalPendiente
			FROM pendientes
			GROUP BY idabonado
			""", nativeQuery = true)
	List<ResumenPendientesCuenta> resumenPendientesCierrePorCuentas(
			@Param("cuentas") List<Long> cuentas,
			@Param("facturasExcluidas") List<Long> facturasExcluidas);

	@EntityGraph(attributePaths = { "idmodulo", "idcliente" })
	@Override
	java.util.Optional<Facturas> findById(Long id);

	@Query("""
			SELECT f
			FROM Facturas f
			LEFT JOIN FETCH f.idcliente
			LEFT JOIN FETCH f.idmodulo
			WHERE f.idfactura = :idfactura
			""")
	Optional<Facturas> findDetalleById(@Param("idfactura") Long idfactura);

	// VALIDACION DE LA ULTIMA FACTURA DEL RECAUDADOR
	@Query(value = "select *, substring(nrofactura, 9) as nrofac from facturas where nrofactura like %?1% and not nrofactura  is null order by nrofac desc limit 1;", nativeQuery = true)
	public Facturas validarUltimafactura(String codrecaudador);

	@Query(nativeQuery = true, value = "select * from facturas f where f.usuariocobro = ?1 and (f.fechacobro between ?2 and ?3)")
	public List<Facturas> findByUsucobro(Long idusuario, Date dfecha, Date hfecha);

	@Query(nativeQuery = true, value = "select * from facturas f where f.fechacobro = ?1 ")
	public List<FacturasI> findByFechacobro(Date fechacobro);

	@SuppressWarnings("null")
	@Query(value = "SELECT * FROM facturas order by idfactura DESC LIMIT 12", nativeQuery = true)
	public List<Facturas> findAll();

	@Query(value = "SELECT * FROM facturas AS f WHERE f.idfactura >= ?1 and f.idfactura <= ?2 ", nativeQuery = true)
	public List<Facturas> findDesde(Long desde, Long hasta);

	// Planillas por Cliente
	@EntityGraph(attributePaths = { "idmodulo", "idcliente" })
	public List<Facturas> findByIdcliente_IdclienteAndTotaltarifaGreaterThanOrderByIdfacturaDesc(
			Long idcliente,
			BigDecimal totaltarifa,
			Pageable pageable);

	@EntityGraph(attributePaths = { "idmodulo", "idcliente" })
	@Query("SELECT f FROM Facturas f WHERE f.idcliente.idcliente = :cliente AND f.totaltarifa > 0 ORDER BY f.idfactura DESC")
	Page<Facturas> findPlanillasClientePage(@Param("cliente") Long cliente, Pageable pageable);

	// 15 Planillas de un Abonado
	@Query("""
			SELECT f
			FROM Facturas f
			LEFT JOIN FETCH f.idcliente
			LEFT JOIN FETCH f.idmodulo
			WHERE f.idabonado = ?1
			ORDER BY f.idfactura DESC
			""")
	public List<Facturas> findByIdabonado(Long idabonado);

	@Query("""
			SELECT f
			FROM Facturas f
			LEFT JOIN FETCH f.idcliente
			LEFT JOIN FETCH f.idmodulo
			WHERE f.idabonado = :idabonado
			  AND f.idmodulo.idmodulo = :idmodulo
			  AND f.feccrea = :feccrea
			  AND f.fechaeliminacion IS NULL
			ORDER BY f.idfactura DESC
			""")
	List<Facturas> findByIdabonadoAndModuloAndFecha(
			@Param("idabonado") Long idabonado,
			@Param("idmodulo") Long idmodulo,
			@Param("feccrea") LocalDate feccrea);

	@Query(value = "SELECT * FROM facturas f WHERE f.idabonado=?1 and f.fechaeliminacion is null ORDER BY idfactura DESC LIMIT ?2", nativeQuery = true)
	public List<Facturas> findByIdabonadoLimit(Long idabonado, Long limit);

	@EntityGraph(attributePaths = { "idmodulo", "idcliente" })
	Page<Facturas> findByIdabonadoAndFechaeliminacionIsNullOrderByIdfacturaDesc(Long idabonado, Pageable pageable);

	// Planillas por Abonado y Fecha
	@EntityGraph(attributePaths = { "idmodulo", "idcliente" })
	@Query("SELECT f FROM Facturas f WHERE f.idabonado = :idabonado AND f.feccrea BETWEEN :fechaDesde AND :fechaHasta AND totaltarifa > 0 order by feccrea desc")
	List<Facturas> findByAbonadoAndFechaCreacionRange(@Param("idabonado") Long idabonado,
			@Param("fechaDesde") LocalDate fechaDesde, @Param("fechaHasta") LocalDate fechaHasta);

	// Planillas por Cliente (sinCobrar)
	@Query("""
			SELECT f
			FROM Facturas f
			LEFT JOIN FETCH f.idcliente
			LEFT JOIN FETCH f.idmodulo
			WHERE f.totaltarifa > 0
			  AND f.idcliente.idcliente = ?1
			  AND ((((f.estado = 1 OR f.estado = 2) AND f.fechacobro IS NULL) OR f.estado = 3))
			  AND f.fechaconvenio IS NULL
			  AND f.fechaeliminacion IS NULL
			ORDER BY f.idfactura
			""")
	public List<Facturas> findSinCobro(Long idcliente);

	// Planillas por Cliente (sinCobrar para cartera vencida)
	@Query(value = """
			SELECT
			    rf.idfactura_facturas AS factura,
			    c.nombre AS nombre,
			    c.idcliente AS idcliente,
			    m.descripcion AS modulo,
			    CAST(SUM(ROUND(CAST(rf.cantidad * rf.valorunitario AS numeric), 2)) AS numeric(18,2)) AS total,
			    f.idabonado AS cuenta,
			    CAST(tf.totalFactura AS numeric(18,2)) AS totalFactura,
			    f.feccrea AS feccrea
			FROM rubroxfac rf
			JOIN facturas f ON rf.idfactura_facturas = f.idfactura
			JOIN rubros r ON rf.idrubro_rubros = r.idrubro
			JOIN clientes c ON f.idcliente = c.idcliente
			JOIN modulos m ON f.idmodulo = m.idmodulo
			JOIN (
			    SELECT
			        rf2.idfactura_facturas,
			        SUM(ROUND(CAST(rf2.cantidad * rf2.valorunitario AS numeric), 2)) AS totalFactura
			    FROM rubroxfac rf2
			    WHERE (rf2.estado <> 0 OR rf2.estado IS NULL)
			    GROUP BY rf2.idfactura_facturas
			) tf ON tf.idfactura_facturas = f.idfactura
			WHERE f.totaltarifa > 0
			  AND f.idcliente = ?1
			  AND f.feccrea <= ?2
			  AND (((f.estado = 1 OR f.estado = 2) AND (f.fechacobro > ?2 OR f.fechacobro IS NULL)) OR f.estado = 3)
			  AND NOT ((f.idmodulo = 3 AND f.idabonado > 0) OR f.idmodulo = 4)
			  AND f.fechaconvenio IS NULL
			  AND f.fechaeliminacion IS NULL
			  AND rf.idrubro_rubros NOT IN (79, 5, 165)
			  AND (rf.estado <> 0 OR rf.estado IS NULL)
			GROUP BY
			    rf.idfactura_facturas, c.nombre, c.idcliente, m.descripcion, f.idabonado, tf.totalFactura, f.feccrea
			ORDER BY total DESC
			""", nativeQuery = true)
	public List<CVFacturasNoConsumo> SinCobroOfCV(Long idcliente, LocalDate date);

	@Query(value = """
			    SELECT
			      f.idfactura,
			      f.idmodulo,
			      CAST(SUM(ROUND(CAST(rf.cantidad * rf.valorunitario AS numeric), 2)) AS numeric(18,2)) AS total,
			      f.idcliente,
			      f.idabonado,
			      CASE WHEN f.idmodulo = 4 THEN e.feccrea ELSE f.feccrea END AS feccrea,
			      f.formapago,
			      f.estado,
			      f.pagado,
			      f.swcondonar,
				  m.descripcion as modulo,
				  c.nombre as nombre,
				  c.cedula as cedula,
				  COALESCE(NULLIF(TRIM(a.direccionubicacion), ''), c.direccion) as direccionubicacion

			    FROM facturas f
			    JOIN rubroxfac rf ON rf.idfactura_facturas = f.idfactura
			      AND (rf.estado <> 0 OR rf.estado IS NULL)
				LEFT JOIN modulos m ON f.idmodulo = m.idmodulo
				LEFT JOIN clientes c ON f.idcliente = c.idcliente
				LEFT JOIN abonados a ON f.idabonado = a.idabonado
				LEFT JOIN lecturas l ON l.idfactura = f.idfactura
				LEFT JOIN emisiones e ON e.idemision = l.idemision

			    WHERE
			      f.idcliente = ?1
			      AND (
			        ((f.estado = 1 OR f.estado = 2) AND f.fechacobro IS NULL)
			        OR f.estado = 3
			      )
			      AND f.fechaeliminacion IS NULL
			      AND f.fechaconvenio IS NULL

			    GROUP BY
			      f.idfactura, f.idmodulo, f.idcliente, f.idabonado, f.feccrea, e.feccrea,
			      f.formapago, f.estado, f.pagado, f.swcondonar,
			      m.descripcion, c.nombre, c.cedula, a.direccionubicacion, c.direccion
			    HAVING SUM(ROUND(CAST(rf.cantidad * rf.valorunitario AS numeric), 2)) > 0
			    ORDER BY
			      f.idabonado ASC, CASE WHEN f.idmodulo = 4 THEN e.feccrea ELSE f.feccrea END ASC
			""", nativeQuery = true)
	List<FacSinCobrar> findFacSincobro(Long idcliente);

	@Query(value = """
			SELECT
			  f.idfactura,
			  f.idmodulo,
			  CAST(tf.total AS numeric(18,2)) AS total,
			  f.idcliente,
			  f.idabonado,
			  CASE WHEN f.idmodulo = 4 THEN e.feccrea ELSE f.feccrea END AS feccrea,
			  f.formapago,
			  f.estado,
			  f.pagado,
			  f.swcondonar
			FROM facturas f
			JOIN (
			  SELECT
			    rf.idfactura_facturas,
			    SUM(ROUND(CAST(rf.cantidad * rf.valorunitario AS numeric), 2)) AS total
			  FROM rubroxfac rf
			  WHERE (rf.estado <> 0 OR rf.estado IS NULL)
			  GROUP BY rf.idfactura_facturas
			) tf ON tf.idfactura_facturas = f.idfactura
			LEFT JOIN lecturas l ON l.idfactura = f.idfactura
			LEFT JOIN emisiones e ON e.idemision = l.idemision
			WHERE tf.total > 0
			  AND f.idabonado = ?1
			  AND (((f.estado = 1 OR f.estado = 2) AND f.fechacobro IS NULL) OR f.estado = 3)
			  AND f.fechaeliminacion IS NULL
			  AND f.fechaconvenio IS NULL
			ORDER BY f.idabonado ASC, CASE WHEN f.idmodulo = 4 THEN e.feccrea ELSE f.feccrea END ASC
			""", nativeQuery = true)
	public List<FacSinCobrar> findFacSincobroByCuetna(Long cuenta);

	/* OPCION SOLO PARA REALIZAR EL CAMBIO DE PROPIETARIO */
	@Query(value = """
			SELECT
			  f.idfactura,
			  f.idmodulo,
			  CAST(tf.total AS numeric(18,2)) AS total,
			  f.idcliente,
			  f.idabonado,
			  f.feccrea,
			  f.formapago,
			  f.estado,
			  f.pagado,
			  f.swcondonar
			FROM facturas f
			JOIN (
			  SELECT
			    rf.idfactura_facturas,
			    SUM(ROUND(CAST(rf.cantidad * rf.valorunitario AS numeric), 2)) AS total
			  FROM rubroxfac rf
			  WHERE (rf.estado <> 0 OR rf.estado IS NULL)
			  GROUP BY rf.idfactura_facturas
			) tf ON tf.idfactura_facturas = f.idfactura
			WHERE f.idabonado = ?1
			  AND ((f.estado = 1 OR f.estado = 2) AND f.fechacobro IS NULL)
			  AND f.fechaeliminacion IS NULL
			  AND f.fechaconvenio IS NULL
			ORDER BY f.idabonado ASC, f.idfactura DESC
			""", nativeQuery = true)
	public List<FacSinCobrar> findByCuenta(Long cuenta);

	@Query(value = """
			WITH pendientes AS MATERIALIZED (
			  SELECT f.* FROM facturas f
			  WHERE f.idabonado = ?1
			    AND (((f.estado = 1 OR f.estado = 2) AND f.fechacobro IS NULL) OR f.estado = 3)
			    AND f.fechaeliminacion IS NULL
			    AND f.fechaconvenio IS NULL
			), totales AS (
			  SELECT rf.idfactura_facturas,
			    SUM(ROUND(CAST(rf.cantidad * rf.valorunitario AS numeric), 2)) AS total
			  FROM rubroxfac rf
			  JOIN pendientes p ON p.idfactura = rf.idfactura_facturas
			  WHERE (rf.estado <> 0 OR rf.estado IS NULL)
			  GROUP BY rf.idfactura_facturas
			)
			SELECT f.idfactura, f.idmodulo, CAST(tf.total AS numeric(18,2)) AS total,
			  f.idcliente, f.idabonado, f.feccrea, f.formapago, f.estado, f.pagado,
			  f.swcondonar, m.descripcion AS modulo
			FROM pendientes f
			JOIN totales tf ON tf.idfactura_facturas = f.idfactura
			JOIN modulos m ON f.idmodulo = m.idmodulo
			WHERE tf.total > 0
			ORDER BY f.idabonado ASC, f.feccrea ASC
			""", nativeQuery = true)
	public List<FacSinCobrar> findSincobroByCuetna(Long cuenta);

	// Cartera a una fecha
	@Query(value = "SELECT * FROM facturas WHERE totaltarifa > 0  and (( (estado = 1 or estado = 2) and ( fechacobro>?1 or fechacobro is null)) or estado = 3 ) and fechaconvenio is null and fechaeliminacion is null ORDER BY idabonado, idfactura", nativeQuery = true)
	public List<Facturas> cartera(LocalDate hasta);

	// Cartera de un cliente a una fecha (Facturas)
	@Query(value = "SELECT * FROM facturas WHERE totaltarifa > 0 and idcliente=?1 and feccrea<=?2 and (( (estado = 1 or estado = 2) and ( fechacobro>?2 or fechacobro is null)) or estado = 3 ) and fechaconvenio is null and fechaeliminacion is null ORDER BY idabonado, idfactura", nativeQuery = true)
	public List<Facturas> carteraCliente(Long idcliente, LocalDate hasta);

	// Cartera por cliente a una fecha (Total, ya suma 1 a los del mÃ³dulo 3)
	// @Query(value = "SELECT SUM(CASE WHEN f.idmodulo.id = 3 THEN f.totaltarifa + 1
	// ELSE f.totaltarifa END) AS totalGeneral FROM facturas f JOIN f.clientes c
	// WHERE c.idcliente = :idcliente")
	// @Query(value = "SELECT SUM(CASE WHEN idmodulo = 3 THEN totaltarifa + 1 ELSE
	// totaltarifa END) AS totalGeneral FROM facturas WHERE totaltarifa > 0 and
	// idcliente=?1 and feccrea<=?2 and (( (estado = 1 or estado = 2) and (
	// fechacobro>?2 or fechacobro is null)) or estado = 3 ) and fechaconvenio is
	// null and fechaeliminacion is null", nativeQuery = true)
	@Query(value = "SELECT SUM(ROUND(CAST(rf.cantidad * rf.valorunitario AS numeric), 2)) AS totalGeneral FROM facturas f join rubroxfac rf on f.idfactura = rf.idfactura_facturas and (rf.estado <> 0 or rf.estado is null) join rubros r on r.idrubro = rf.idrubro_rubros WHERE f.totaltarifa > 0 and f.idcliente = ?1 and (( (f.estado = 1 or f.estado = 2) and ( f.fechacobro> ?2 or f.fechacobro is null)) or f.estado = 3 ) and f.fechaconvenio is null and f.fechaeliminacion is null and not r.idrubro = 165 and not r.idrubro = 5 and (rf.estado <> 0 or rf.estado is null)", nativeQuery = true)
	Double totCarteraCliente(@Param("idcliente") Long idcliente, LocalDate hasta);

	// Planilla por ID de factura
	@EntityGraph(attributePaths = { "idcliente", "idmodulo" })
	@Query("""
			SELECT f
			FROM Facturas f
			LEFT JOIN FETCH f.idcliente
			LEFT JOIN FETCH f.idmodulo
			WHERE f.idfactura = ?1
			""")
	public List<Facturas> findByIdfactura(Long idfactura);

	// Alias para compatibilidad con el servicio existente
	default List<Facturas> findByIdFactura(Long idfactura) {
		return findByIdfactura(idfactura);
	}

	// Planilla por nrofactura
	@Query("""
			SELECT DISTINCT f
			FROM Facturas f
			LEFT JOIN FETCH f.idcliente c
			LEFT JOIN FETCH c.idtpidentifica_tpidentifica
			LEFT JOIN FETCH f.idmodulo
			WHERE f.nrofactura = ?1
			ORDER BY f.idfactura
			""")
	public List<Facturas> findByNrofactura(String nrofactura);

	// ID de las Planillas Sin cobrar por Abonado (para Multas)
	@Query(value = "SELECT idfactura FROM facturas WHERE totaltarifa > 0 and idabonado=?1 and (( (estado = 1 or estado = 2) and fechacobro is null) or estado = 3 ) and fechaconvenio is null and fechaanulacion is null and fechaeliminacion is null and fechaconvenio is null and (idmodulo = 3 or idmodulo = 4) ORDER BY idfactura", nativeQuery = true)
	public List<Long> findSinCobroAbo(Long idabonado);

	@Query(value = """
			SELECT COUNT(*)
			FROM facturas
			WHERE totaltarifa > 0
			  AND idabonado = ?1
			  AND idfactura <> ?2
			  AND (((estado = 1 OR estado = 2) AND fechacobro IS NULL) OR estado = 3)
			  AND fechaconvenio IS NULL
			  AND fechaanulacion IS NULL
			  AND fechaeliminacion IS NULL
			  AND (idmodulo = 3 OR idmodulo = 4)
			""", nativeQuery = true)
	long countPendientesMultaExcluyendoFacturaActual(Long idabonado, Long idfacturaActual);

	@Query(value = "SELECT idfactura FROM facturas WHERE totaltarifa > 0 and idabonado=?1 and (( (estado = 1 or estado = 2) and fechacobro is null) or estado = 3 ) and fechaconvenio is null and fechaanulacion is null and fechaeliminacion is null and fechaconvenio is null ORDER BY idfactura", nativeQuery = true)
	public List<Long> coutPendientes(Long idabonado);

	// Planillas Sin cobrar por modulo y Abonado (para Convenios)
	@Query(value = "SELECT * FROM facturas WHERE totaltarifa > 0 and idmodulo=?1 and idabonado=?2 and (( (estado = 1 or estado = 2) and fechacobro is null) or estado = 3 ) and fechaconvenio is null and fechaeliminacion is null and fechaconvenio is null ORDER BY idfactura", nativeQuery = true)
	public List<Facturas> findSinCobrarAbo(Long idmodulo, Long idabonado);

	@Query(value = "SELECT * FROM facturas WHERE totaltarifa > 0 and (idmodulo = 3 or idmodulo = 4) and idabonado=?1 and (( (estado = 1 or estado = 2) and fechacobro is null) or estado = 3 ) and fechaconvenio is null and fechaeliminacion is null and fechaconvenio is null ORDER BY idfactura", nativeQuery = true)
	public List<Facturas> findSinCobrarAboMod(Long idabonado);

	@Query(value = "SELECT count (*) FROM facturas WHERE totaltarifa > 0 and (idmodulo = 3 or idmodulo = 4) and idabonado=?1 and estado = 1 and fechacobro is null and fechaconvenio is null and fechaanulacion is null and fechaeliminacion is null ", nativeQuery = true)
	public Long countSinCobrarAbo(Long idabonado);

	// Recaudacion diaria - Facturas cobradas <Facturas>
	// @Query(value = "SELECT * FROM facturas WHERE (fechacobro = ?1 or
	// fechatransferencia=?1) and fechaanulacion is null and fechaeliminacion is
	// null ORDER BY idfactura", nativeQuery = true)
	// public List<Facturas> findByFechacobro(LocalDate fecha);
	// Recaudacion diaria - Facturas cobradas
	/*
	 * ========================================= QUERIS PARA RETPORTES
	 * ===========================================
	 */

	/*
	 * GLOBALES
	 */
	// Recaudacion diaria - Facturas cobradas

	/*
	 * @Query("SELECT f, SUM(ROUND(CAST(rf.cantidad * rf.valorunitario AS numeric), 2))AS total, f.swiva FROM Rubroxfac rf "
	 * + "JOIN Facturas f ON rf.idfactura_facturas = f.idfactura "
	 * +
	 * "WHERE date(f.fechacobro) = ?1 AND (f.estado = 1 or f.estado = 2) AND f.fechaeliminacion IS NULL AND not rf.idrubro_rubros = 165  "
	 * + "GROUP BY f.idfactura, f.nrofactura  ORDER BY f.idfactura")
	 * List<Object[]> _findByFechacobroTot(LocalDate fecha);
	 */

	@Query(value = RubrosCobroSql.DIARIO + "SELECT f.idfactura AS idfactura, "
			+ "SUM(CASE WHEN f.swcondonar = true AND rf.idrubro_rubros = 6 THEN 0 ELSE ROUND(CAST(rf.valorunitario * rf.cantidad AS numeric), 2) END) AS total , f.swiva as iva "
			+ "FROM rubros_cobro rf " + "JOIN facturas f ON rf.idfactura_facturas = f.idfactura "
			+ "JOIN rubros r ON r.idrubro = rf.idrubro_rubros "
			+ "WHERE date(f.fechacobro) = ?1 " + "AND (f.estado = 1 OR f.estado = 2) "
			+ "AND f.fechaeliminacion IS NULL " + "AND rf.idrubro_rubros != 165 AND (rf.estado <> 0 OR rf.estado IS NULL) "
			+ "GROUP BY f.idfactura ORDER BY f.nrofactura",

			nativeQuery = true)
	List<RepFacGlobal> findByFechacobroTot(LocalDate fecha);

	/*
	 * @Query(value =
	 * "SELECT f as facturas, SUM(CASE WHEN f.swcondonar = true AND rf.idrubro_rubros = 6 THEN 0 ELSE ROUND(CAST(rf.valorunitario * rf.cantidad AS numeric), 2) END )AS total FROM rubroxfac rf JOIN facturas f ON rf.idfactura_facturas = f.idfactura WHERE date(f.fechacobro) = ?1 AND (f.estado = 1 or f.estado = 2) AND f.fechaeliminacion IS NULL AND not rf.idrubro_rubros = 165 GROUP BY f.idfactura, f.nrofactura  ORDER BY f.idfactura"
	 * , nativeQuery = true)
	 */

	/*
	 * @Query("SELECT f, SUM(ROUND(CAST(rf.cantidad * rf.valorunitario AS numeric), 2)) AS total FROM Facturas f "
	 * + "JOIN Rubroxfac rf ON rf.idfactura_facturas = f.idfactura and rf.estado = 1 " +
	 * "WHERE date(f.fechacobro) = ?1 AND (f.estado = 1 or f.estado = 2) AND f.fechaeliminacion IS NULL AND (f.fechaanulacion <= ?1 or f.fechaanulacion IS NULL)"
	 * + "GROUP BY f.idfactura, f.nrofactura  ORDER BY f.idfactura") List<Object[]>
	 * findByFechacobroTot(LocalDate fecha);
	 */

	// Total diario por Forma de cobro
	@Query(value = RubrosCobroSql.DIARIO + "SELECT fc.descripcion AS formaCobro, SUM(CASE WHEN f.swcondonar = true AND rf.idrubro_rubros = 6 THEN 0 ELSE ROUND(CAST(rf.valorunitario * rf.cantidad AS numeric), 2) END) AS total FROM rubros_cobro rf "
			+ "JOIN Facturas f ON rf.idfactura_facturas = f.idfactura "
			+ "JOIN rubros r ON r.idrubro = rf.idrubro_rubros "
			+ "JOIN Formacobro fc ON fc.idformacobro = f.formapago "
			+ "WHERE f.fechacobro = ?1 AND (f.estado=1 OR f.estado=2) AND f.fechaeliminacion IS NULL AND not rf.idrubro_rubros = 165 AND (rf.estado <> 0 OR rf.estado IS NULL) "
			+ " GROUP BY fc.descripcion ORDER BY fc.descripcion", nativeQuery = true)
	List<Object[]> totalFechaFormacobro(@Param("fecha") LocalDate fecha);
	/*
	 * @Query(value =
	 * "SELECT fc.descripcion AS formaCobro, SUM(ROUND(CAST(rf.cantidad * rf.valorunitario AS numeric), 2)) AS total FROM Facturas f "
	 * + "JOIN Rubroxfac rf ON rf.idfactura_facturas = f.idfactura and rf.estado = 1 " +
	 * "JOIN Formacobro fc ON fc.idformacobro = f.formapago " +
	 * "WHERE f.fechacobro = ?1 AND (f.estado = 1 OR f.estado=2) AND f.fechaeliminacion IS NULL AND (f.fechaanulacion <= ?1 or f.fechaanulacion IS NULL)"
	 * + " GROUP BY fc.descripcion ORDER BY fc.descripcion") List<Object[]>
	 * totalFechaFormacobro(@Param("fecha") LocalDate fecha);
	 */

	/*
	 * POR RANGOS
	 */
	// Total diario por Forma de cobro
	@Query(value = RubrosCobroSql.RANGO + "SELECT fc.descripcion AS formaCobro, SUM(CASE WHEN f.swcondonar = true AND rf.idrubro_rubros = 6 THEN 0 ELSE ROUND(CAST(rf.valorunitario * rf.cantidad AS numeric), 2) END) AS total FROM Facturas f "
			+ "JOIN rubros_cobro rf ON rf.idfactura_facturas = f.idfactura and (rf.estado <> 0 OR rf.estado IS NULL) "
			+ "JOIN rubros r ON r.idrubro = rf.idrubro_rubros "
			+ "JOIN Formacobro fc ON fc.idformacobro = f.formapago "
			+ "WHERE (f.fechacobro BETWEEN ?1 and ?2) AND NOT f.estado = 3  AND f.fechaeliminacion IS NULL AND not rf.idrubro_rubros = 165 AND (rf.estado <> 0 OR rf.estado IS NULL)  GROUP BY fc.descripcion ORDER BY fc.descripcion", nativeQuery = true)
	List<Object[]> totalFechaFormacobroRangos(@Param("d_fecha") LocalDate d_fecha, @Param("d_fecha") LocalDate h_fecha);

	@Query(value = RubrosCobroSql.RANGO + "SELECT f.idfactura AS idfactura, "
			+ "SUM(CASE WHEN f.swcondonar = true AND rf.idrubro_rubros = 6 THEN 0 ELSE ROUND(CAST(rf.valorunitario * rf.cantidad AS numeric), 2) END) AS total , f.swiva as iva "
			+ "FROM rubros_cobro rf JOIN facturas f ON rf.idfactura_facturas = f.idfactura JOIN rubros r ON r.idrubro = rf.idrubro_rubros "
			+ "WHERE (date(f.fechacobro) BETWEEN ?1 AND ?2) AND (f.estado = 1 OR f.estado = 2) "
			+ "AND f.fechaeliminacion IS NULL AND rf.idrubro_rubros != 165 AND (rf.estado <> 0 OR rf.estado IS NULL) "
			+ "GROUP BY f.idfactura ORDER BY f.nrofactura", nativeQuery = true)
	List<RepFacGlobal> findByFechacobroTotRangos(LocalDate d_fecha, LocalDate h_fecha);

	/*
	 * POR RECAUDADOR CON RANGO
	 */
	@Query(value = RubrosCobroSql.RANGO + "SELECT  f.idfactura AS idfactura, SUM(CASE WHEN f.swcondonar = true AND rf.idrubro_rubros = 6 THEN 0 ELSE ROUND(CAST(rf.valorunitario * rf.cantidad AS numeric), 2) END) AS total ,f.swiva as iva FROM Facturas f "
			+ "JOIN rubros_cobro rf ON rf.idfactura_facturas = f.idfactura and (rf.estado <> 0 OR rf.estado IS NULL) "
			+ "JOIN rubros r ON r.idrubro = rf.idrubro_rubros "
			+ "WHERE (date(f.fechacobro) BETWEEN ?1 AND ?2) AND NOT f.estado = 3 AND f.usuariocobro = ?3 AND f.fechaeliminacion IS NULL AND not rf.idrubro_rubros = 165 AND (rf.estado <> 0 OR rf.estado IS NULL) "
			+ "GROUP BY f.idfactura ORDER BY f.nrofactura", nativeQuery = true)
	List<RepFacGlobal> findByFechacobroTotByRecaudador(LocalDate d_fecha, LocalDate h_fecha, Long idrecaudador);

	@Query(value = RubrosCobroSql.RANGO + "SELECT fc.descripcion AS formaCobro, SUM(CASE WHEN f.swcondonar = true AND rf.idrubro_rubros = 6 THEN 0 ELSE ROUND(CAST(rf.valorunitario * rf.cantidad AS numeric), 2) END) AS total FROM Facturas f "
			+ "JOIN rubros_cobro rf ON rf.idfactura_facturas = f.idfactura and (rf.estado <> 0 OR rf.estado IS NULL) "
			+ "JOIN rubros r ON r.idrubro = rf.idrubro_rubros "
			+ "JOIN Formacobro fc ON fc.idformacobro = f.formapago "
			+ "WHERE (f.fechacobro BETWEEN ?1 and ?2) AND NOT f.estado = 3 AND f.usuariocobro = ?3 AND f.fechaeliminacion IS NULL AND not rf.idrubro_rubros = 165 AND (rf.estado <> 0 OR rf.estado IS NULL)  GROUP BY fc.descripcion  ORDER BY fc.descripcion", nativeQuery = true)
	List<Object[]> totalFechaFormacobroByRecaudador(@Param("d_fecha") LocalDate d_fecha,
			@Param("d_fecha") LocalDate h_fecha, @Param("recaudador") Long idrecaudador);

	// Cuenta las Facturas pendientes de un Abonado
	@Query("SELECT COUNT(*) FROM Facturas f WHERE f.totaltarifa > 0 and f.idabonado=?1 and (( (f.estado = 1 or f.estado = 2) and f.fechacobro is null) or f.estado = 3 ) AND f.fechaeliminacion IS NULL and not f.idmodulo = 27 and fechaconvenio is null")
	long countFacturasByAbonadoAndPendientes(@Param("idabonado") Long idabonado);

	// Listado de facturas anuladas
	@Query(value = " select * from facturas f where not f.fechaanulacion is null  and  not f.usuarioanulacion  is null order by f.fechaanulacion desc limit ?1", nativeQuery = true)
	public List<Facturas> fingAllFacturasAnuladas(Long limit);

	// Listado de facturas cobradas por cliente
	@Query("""
			SELECT f
			FROM Facturas f
			LEFT JOIN FETCH f.idcliente
			LEFT JOIN FETCH f.idmodulo
			WHERE f.idcliente.idcliente = ?1
			  AND f.pagado = 1
			  AND f.fechaeliminacion IS NULL
			ORDER BY f.idfactura DESC
			""")
	public List<Facturas> findCobradasByCliente(Long idcliente);

	// Listado de facturas eliminadas
	@Query(value = "select * from facturas f where not f.fechaeliminacion is null and not f.usuarioeliminacion is null order by f.fechaeliminacion desc limit ?1", nativeQuery = true)
	public List<Facturas> fingAllFacturasEliminadas(Long limit);

	@Query("""
			SELECT f
			FROM Facturas f
			LEFT JOIN FETCH f.idcliente
			LEFT JOIN FETCH f.idmodulo
			WHERE f.fechaanulacion BETWEEN ?1 AND ?2
			ORDER BY f.fechaanulacion DESC
			""")
	public List<Facturas> findByFecAnulacion(LocalDate d, LocalDate h);
	@Query("""
			SELECT f
			FROM Facturas f
			LEFT JOIN FETCH f.idcliente
			LEFT JOIN FETCH f.idmodulo
			WHERE f.fechaeliminacion BETWEEN ?1 AND ?2
			ORDER BY f.fechaeliminacion DESC
			""")
	public List<Facturas> findByFecEliminacion(LocalDate d, LocalDate h);

	/* REPORTE PARA ANULACIONES Y BAJAS */

	/* COBRADAS POR RANGO */
	@Query(value = "select * from facturas f where f.fechacobro between ?1 and ?2 and f.pagado = 1 and f.fechaeliminacion is null", nativeQuery = true)
	public List<Facturas> findFechaCobro(LocalDate d, LocalDate h);

	/* REPORTE DE FACTURAS ELIMINADAS POR RANGO DE FECHA */
	@Query(value = "select f.idfactura as idfactura ,u.nomusu as nomusu, f.razoneliminacion as razoneliminacion, m.descripcion as modulo ,c.nombre as nombre, sum(ROUND(CAST(rf.valorunitario * rf.cantidad AS numeric), 2)) as total from rubroxfac rf join facturas f on rf.idfactura_facturas = f.idfactura join rubros r on r.idrubro = rf.idrubro_rubros join modulos m on f.idmodulo = m.idmodulo join usuarios u on f.usuarioeliminacion = u.idusuario left join clientes c on f.idcliente = c.idcliente where f.fechaeliminacion between ?1 and ?2 and (rf.estado <> 0 or rf.estado is null) group by f.idfactura, m.idmodulo, u.idusuario, c.nombre ", nativeQuery = true)
	public List<RepFacEliminadas> findEliminadasXfecha(LocalDate d, LocalDate h);

	/* REPORTE DE FACTURAS ANULADAS POR RANGO DE FECHA */
	@Query(value = "select f.idfactura as idfactura ,u.nomusu as nomusu, f.razonanulacion  as razoneliminacion, m.descripcion as modulo ,c.nombre as nombre, sum(ROUND(CAST(rf.valorunitario * rf.cantidad AS numeric), 2)) as total from rubroxfac rf join facturas f on rf.idfactura_facturas = f.idfactura join rubros r on r.idrubro = rf.idrubro_rubros join modulos m on f.idmodulo = m.idmodulo join usuarios u on f.usuarioanulacion = u.idusuario left join clientes c on f.idcliente = c.idcliente where f.fechaanulacion between ?1 and ?2 and (rf.estado <> 0 or rf.estado is null) group by f.idfactura, m.idmodulo, u.idusuario, c.nombre ", nativeQuery = true)
	public List<RepFacEliminadas> findAnuladasXfecha(LocalDate d, LocalDate h);

	// @Query(value = "select rf.idfactura_facturas as idfactura, sum(rf.cantidad *
	// rf.valorunitario) as suma,f.feccrea from facturas f join rubroxfac rf on
	// f.idfactura = rf.idfactura_facturas and rf.estado = 1 where f.idfactura = ?1 and not (
	// rf.idrubro_rubros = 165 or rf.idrubro_rubros = 5) group by
	// rf.idfactura_facturas , f.feccrea ", nativeQuery = true)
	@Query(value = "select rf.idfactura_facturas as idfactura, sum(ROUND(CAST(rf.cantidad * rf.valorunitario AS numeric), 2)) as suma, f.feccrea, f.formapago, f.fechatransferencia from facturas f join rubroxfac rf on f.idfactura = rf.idfactura_facturas and (rf.estado <> 0 or rf.estado is null) join rubros r on r.idrubro = rf.idrubro_rubros  where f.idfactura = ?1 and not ( rf.idrubro_rubros = 165 or rf.idrubro_rubros = 5 ) and (rf.estado <> 0 or rf.estado is null) group by rf.idfactura_facturas , f.feccrea, f.formapago, f.fechatransferencia ", nativeQuery = true)
	public List<FacIntereses> getForIntereses(Long idfactura);

	/*
	 * REPORTE DE TRANSFERENCIAS
	 */
	// TRANSFERENCIAS REALIZADAS POR RANGO
	@Query(value = "select f.idfactura as idfactura, f.fechatransferencia as fechatransferencia, f.nrofactura as nrofactura, f.formapago as formapago, sum(ROUND(CAST(rf.cantidad * rf.valorunitario AS numeric), 2)) as valor, c.nombre as nombre, c.cedula as cedula, f.swiva as swiva from rubroxfac rf join facturas f on rf.idfactura_facturas = f.idfactura join rubros r on r.idrubro = rf.idrubro_rubros join abonados a on f.idabonado = a.idabonado join clientes c on a.idresponsable = c.idcliente where f.fechacobro between ?1 and ?2 and f.formapago = 4 and f.estado = 1 and f.fechaeliminacion is null and f.fechaconvenio is null and (rf.estado <> 0 or rf.estado is null) group by f.idfactura, f.nrofactura, f.fechatransferencia, f.formapago, f.swiva, c.nombre, c.cedula", nativeQuery = true)
	public List<R_transferencias> transferenciasCobradas(Date d_fecha, Date h_fecha);

	@Query(value = "select f.idfactura,f.nrofactura, sum(ROUND(CAST(rf.cantidad * rf.valorunitario AS numeric), 2) ) as total, f.fechatransferencia, f.idmodulo, c.nombre from rubroxfac rf join facturas f on rf.idfactura_facturas = f.idfactura join rubros r on r.idrubro = rf.idrubro_rubros join abonados a on f.idabonado = a.idabonado join clientes c on a.idresponsable = c.idcliente where f.fechatransferencia between ?1 and ?2 and f.formapago = 4 and f.fechaeliminacion is null and f.fechaconvenio is null and (rf.estado <> 0 or rf.estado is null) group by f.idfactura, f.nrofactura, c.nombre", nativeQuery = true)
	public List<FacTransferencias> getFacAllTransferidas(LocalDate d, LocalDate h);

	@Query(value = "select f.idfactura, sum(ROUND(CAST(rf.cantidad * rf.valorunitario AS numeric), 2) ) as total, f.fechatransferencia, f.idmodulo, c.nombre from rubroxfac rf join facturas f on rf.idfactura_facturas = f.idfactura join rubros r on r.idrubro = rf.idrubro_rubros join abonados a on f.idabonado = a.idabonado join clientes c on a.idresponsable = c.idcliente where f.fechatransferencia between ?1 and ?2 and f.formapago = 4 and f.pagado = 1 and f.estado = 1 and f.fechaeliminacion is null and f.fechaconvenio is null and (rf.estado <> 0 or rf.estado is null) group by f.idfactura, c.nombre", nativeQuery = true)
	public List<FacTransferencias> getFacPagadasTransferidas(LocalDate d, LocalDate h);

	@Query(value = "select f.idfactura, sum(ROUND(CAST(rf.cantidad * rf.valorunitario AS numeric), 2) ) as total, f.fechatransferencia, f.idmodulo, c.nombre from rubroxfac rf join facturas f on rf.idfactura_facturas = f.idfactura join rubros r on r.idrubro = rf.idrubro_rubros join abonados a on f.idabonado = a.idabonado join clientes c on a.idresponsable = c.idcliente where f.fechatransferencia between ?1 and ?2 and f.formapago = 4 and f.pagado = 1 and f.estado = 3 and f.fechaeliminacion is null and f.fechaconvenio is null and (rf.estado <> 0 or rf.estado is null) group by f.idfactura, c.nombre", nativeQuery = true)
	public List<FacTransferencias> getFacNoPagadasTransferidas(LocalDate d, LocalDate h);

	/* CARTERA VENCIDA POR FACTURAS */
	@Query(value = "SELECT" +
			"    rf.idfactura_facturas as factura," +
			"    c.nombre," +
			"    m.descripcion as modulo," +
			"    SUM(ROUND(CAST(rf.cantidad * rf.valorunitario AS numeric), 2)) AS total," +
			"    l.idabonado_abonados as cuenta," +
			"    e.emision ," +
			"    l.lecturaactual - l.lecturaanterior as m3" +
			" FROM" +
			" rubroxfac rf" +
			" JOIN facturas f ON rf.idfactura_facturas = f.idfactura" +
			" JOIN rubros r ON rf.idrubro_rubros = r.idrubro" +
			" JOIN clientes c ON f.idcliente = c.idcliente" +
			" JOIN modulos m ON f.idmodulo = m.idmodulo" +
			" JOIN lecturas l ON f.idfactura = l.idfactura " +
			" join emisiones e on l.idemision = e.idemision " +
			" WHERE" +
			"    f.totaltarifa > 0 and f.feccrea <= ?1 " +
			"    AND ((f.estado = 1 OR f.estado = 2) AND (f.fechacobro > ?1 OR f.fechacobro IS NULL ) or f.estado = 3)"
			+
			"    AND f.fechaconvenio IS NULL" +
			"    AND f.fechaeliminacion IS NULL AND rf.idrubro_rubros NOT IN (79, 5, 165)" +
			"    AND (rf.estado <> 0 OR rf.estado IS NULL)" +
			" GROUP BY" +
			"     rf.idfactura_facturas, c.nombre, m.descripcion, l.idlectura, l.idabonado_abonados , e.emision" +
			" ORDER BY" +
			" total DESC;", nativeQuery = true)
	public List<CarteraVencidaFacturas> getCVByFacturasConsumo(LocalDate fecha);

	@Query(value = "SELECT" +
			"    rf.idfactura_facturas as factura," +
			"    c.nombre, c.idcliente," +
			"    m.descripcion as modulo," +
			"    SUM(ROUND(CAST(rf.cantidad * rf.valorunitario AS numeric), 2)) AS total," +
			"    l.idabonado_abonados as cuenta," +
			"    e.emision," +
			"    l.lecturaactual - l.lecturaanterior as m3" +
			" FROM rubroxfac rf" +
			" JOIN facturas f ON rf.idfactura_facturas = f.idfactura" +
			" JOIN rubros r ON rf.idrubro_rubros = r.idrubro" +
			" JOIN clientes c ON f.idcliente = c.idcliente" +
			" JOIN modulos m ON f.idmodulo = m.idmodulo" +
			" JOIN lecturas l ON f.idfactura = l.idfactura" +
			" JOIN emisiones e ON l.idemision = e.idemision" +
			" WHERE f.totaltarifa > 0 AND f.feccrea <= ?1" +
			" AND ((f.estado = 1 OR f.estado = 2) AND (f.fechacobro > ?1 OR f.fechacobro IS NULL) OR f.estado = 3)" +
			" AND f.fechaconvenio IS NULL" +
			" AND f.fechaeliminacion IS NULL AND rf.idrubro_rubros NOT IN (79, 5, 165)" +
			" AND (rf.estado <> 0 OR rf.estado IS NULL)" +
			" GROUP BY rf.idfactura_facturas, c.nombre, c.idcliente, m.descripcion, l.idlectura, l.idabonado_abonados, e.emision ORDER BY total DESC", countQuery = "SELECT COUNT(DISTINCT rf.idfactura_facturas) "
					+
					"FROM rubroxfac rf " +
					"JOIN facturas f ON rf.idfactura_facturas = f.idfactura " +
					"JOIN rubros r ON r.idrubro = rf.idrubro_rubros " +
					"JOIN lecturas l ON f.idfactura = l.idfactura " +
					"WHERE f.totaltarifa > 0 AND f.feccrea <= ?1 " +
					"AND ((f.estado = 1 OR f.estado = 2) AND (f.fechacobro >= ?1 OR f.fechacobro IS NULL) OR f.estado = 3) "
					+
					"AND f.fechaconvenio IS NULL " +
					"AND f.fechaeliminacion IS NULL AND rf.idrubro_rubros NOT IN (79, 5, 165) AND (rf.estado <> 0 OR rf.estado IS NULL)",

			nativeQuery = true)
	Page<CarteraVencidaFacturas> getCVByConsumo(LocalDate fecha, Pageable pageable);

	@Query(value = "SELECT" + //
			"    rf.idfactura_facturas as factura," + //
			"    c.nombre," + //
			"    m.descripcion as modulo," + //
			"    SUM(ROUND(CAST(rf.cantidad * rf.valorunitario AS numeric), 2)) AS total, " + //
			"    f.idabonado as cuenta " + //
			" FROM" + //
			"    rubroxfac rf" + //
			" JOIN facturas f ON rf.idfactura_facturas = f.idfactura" + //
			" JOIN rubros r ON rf.idrubro_rubros = r.idrubro" + //
			" JOIN clientes c ON f.idcliente = c.idcliente" + //
			" JOIN modulos m ON f.idmodulo = m.idmodulo" + //
			" WHERE" + //
			"    f.totaltarifa > 0 and f.feccrea <= ?1 " + //
			"    AND ((f.estado = 1 OR f.estado = 2) AND (f.fechacobro > ?1 OR f.fechacobro IS NULL ) or f.estado = 3)"
			+
			"    and not ( (f.idmodulo = 3 and f.idabonado > 0) or f.idmodulo = 4 )" + //
			"    AND f.fechaconvenio IS NULL" + //
			"    AND f.fechaeliminacion IS NULL AND rf.idrubro_rubros NOT IN (79, 5, 165)" + //
			"    AND (rf.estado <> 0 OR rf.estado IS NULL)" + //
			" GROUP BY" + //
			"     rf.idfactura_facturas, c.nombre, m.descripcion, f.idabonado  " + //
			" ORDER BY" + //
			" total desc;", nativeQuery = true)
	public List<CVFacturasNoConsumo> getCVByFacturasNoConsumo(LocalDate fecha);

	@Query(value = "SELECT" + //
			"    rf.idfactura_facturas as factura," + //
			"    c.nombre, c.idcliente," + //
			"    m.descripcion as modulo," + //
			"    SUM(ROUND(CAST(rf.cantidad * rf.valorunitario AS numeric), 2)) AS total, " + //
			"    f.idabonado as cuenta " + //
			" FROM" + //
			"    rubroxfac rf" + //
			" JOIN facturas f ON rf.idfactura_facturas = f.idfactura" + //
			" JOIN rubros r ON rf.idrubro_rubros = r.idrubro" + //
			" JOIN clientes c ON f.idcliente = c.idcliente" + //
			" JOIN modulos m ON f.idmodulo = m.idmodulo" + //
			" WHERE" + //
			"    f.totaltarifa > 0 and f.feccrea < ?1 " + //
			"    AND ((f.estado = 1 OR f.estado = 2) AND (f.fechacobro >= ?1 OR f.fechacobro IS NULL ) or f.estado = 3)"
			+
			"    and not ( (f.idmodulo = 3 and f.idabonado > 0) or f.idmodulo = 4 )" + //
			"    AND f.fechaconvenio IS NULL" + //
			"    AND f.fechaeliminacion IS NULL AND rf.idrubro_rubros NOT IN (79, 5, 165)" + //
			"    AND (rf.estado <> 0 OR rf.estado IS NULL)" + //
			" GROUP BY" + //
			"     rf.idfactura_facturas, c.nombre, c.idcliente, m.descripcion, f.idabonado  " + //
			" ORDER BY" + //
			" total DESC", countQuery = "SELECT COUNT(DISTINCT rf.idfactura_facturas) " + //
					"FROM rubroxfac rf " + //
					"JOIN facturas f ON rf.idfactura_facturas = f.idfactura " + //
					"JOIN rubros r ON r.idrubro = rf.idrubro_rubros " + //
					"WHERE f.totaltarifa > 0 and f.feccrea <= ?1 " + //
					"AND ((f.estado = 1 OR f.estado = 2) AND (f.fechacobro >= ?1 OR f.fechacobro IS NULL ) or f.estado = 3) "
					+ //
					"AND not ( (f.idmodulo = 3 and f.idabonado > 0) or f.idmodulo = 4 ) " + //
					"AND f.fechaconvenio IS NULL " + //
					"AND f.fechaeliminacion IS NULL AND rf.idrubro_rubros NOT IN (79, 5, 165) AND (rf.estado <> 0 OR rf.estado IS NULL)", nativeQuery = true)
	public Page<CVFacturasNoConsumo> getCVByNoConsumo(LocalDate fecha, Pageable pageable);

	@Query(value = """
			WITH facturas_filtradas AS (
			    SELECT
			        f.idfactura,
			        f.idabonado
			    FROM facturas f
			    JOIN abonados a ON a.idabonado = f.idabonado
			    WHERE f.totaltarifa > 0
			      AND f.feccrea <= :fecha
			      AND (((f.estado = 1 OR f.estado = 2) AND (f.fechacobro >= :fecha OR f.fechacobro IS NULL)) OR f.estado = 3)
			      AND f.fechaconvenio IS NULL
			      AND f.fechaeliminacion IS NULL
			      AND (f.idmodulo = 3 OR f.idmodulo = 4)
			      AND f.idabonado > 0
			      AND (:estado IS NULL OR a.estado = :estado)
			      AND (:idcategoria IS NULL OR a.idcategoria_categorias = :idcategoria)
			      AND (:idruta IS NULL OR a.idruta_rutas = :idruta)
			),
			rubros_por_factura AS (
			    SELECT
			        rf.idfactura_facturas AS idfactura,
			        CAST(COALESCE(SUM(ROUND(CAST(rf.cantidad * rf.valorunitario AS numeric), 2)), 0) AS numeric(18,2)) AS valor
			    FROM rubroxfac rf
			    WHERE rf.idrubro_rubros NOT IN (79, 5, 165)
			      AND (rf.estado <> 0 OR rf.estado IS NULL)
			    GROUP BY rf.idfactura_facturas
			),
			intereses_por_factura AS (
			    SELECT
			        t.idfactura,
			        CAST(COALESCE(SUM(t.interesapagar), 0) AS numeric(18,2)) AS interes
			    FROM tmpinteresxfac t
			    GROUP BY t.idfactura
			)
			SELECT
			    a.idabonado AS cuenta,
			    c.idcliente AS idcliente,
			    c.nombre AS responsable,
			    c.cedula AS identificacion,
			    ct.descripcion AS categoria,
			    r.descripcion AS ruta,
			    a.estado AS estado,
			    CAST(COALESCE(SUM(rpf.valor), 0) AS numeric(18,2)) AS valor,
			    CAST(COALESCE(SUM(ipf.interes), 0) AS numeric(18,2)) AS interes,
			    CAST(COALESCE(SUM(rpf.valor), 0) + COALESCE(SUM(ipf.interes), 0) AS numeric(18,2)) AS totaldeuda,
			    COUNT(DISTINCT ff.idfactura) AS facturas
			FROM abonados a
			JOIN clientes c ON a.idresponsable = c.idcliente
			JOIN categorias ct ON a.idcategoria_categorias = ct.idcategoria
			JOIN rutas r ON a.idruta_rutas = r.idruta
			JOIN facturas_filtradas ff ON ff.idabonado = a.idabonado
			LEFT JOIN rubros_por_factura rpf ON rpf.idfactura = ff.idfactura
			LEFT JOIN intereses_por_factura ipf ON ipf.idfactura = ff.idfactura
			GROUP BY
			    a.idabonado, c.idcliente, c.nombre, c.cedula, ct.descripcion, r.descripcion, a.estado
			ORDER BY valor DESC
			""", countQuery = """
			SELECT COUNT(*)
			FROM (
			    SELECT a.idabonado
			    FROM abonados a
			    JOIN clientes c ON a.idresponsable = c.idcliente
			    JOIN categorias ct ON a.idcategoria_categorias = ct.idcategoria
			    JOIN rutas r ON a.idruta_rutas = r.idruta
			    JOIN facturas f ON f.idabonado = a.idabonado
			    JOIN rubroxfac rf ON rf.idfactura_facturas = f.idfactura
			    WHERE f.totaltarifa > 0
			      AND f.feccrea <= :fecha
			      AND (((f.estado = 1 OR f.estado = 2) AND (f.fechacobro >= :fecha OR f.fechacobro IS NULL)) OR f.estado = 3)
			      AND f.fechaconvenio IS NULL
			      AND f.fechaeliminacion IS NULL
			      AND (f.idmodulo = 3 OR f.idmodulo = 4)
			      AND f.idabonado > 0
			      AND rf.idrubro_rubros NOT IN (79, 5, 165)
			      AND (rf.estado <> 0 OR rf.estado IS NULL)
			      AND (:estado IS NULL OR a.estado = :estado)
			      AND (:idcategoria IS NULL OR a.idcategoria_categorias = :idcategoria)
			      AND (:idruta IS NULL OR a.idruta_rutas = :idruta)
			    GROUP BY a.idabonado
			) sub
			""", nativeQuery = true)
	Page<CVAbonados> getCVAbonados(
			@Param("fecha") LocalDate fecha,
			@Param("estado") Long estado,
			@Param("idcategoria") Long idcategoria,
			@Param("idruta") Long idruta,
			Pageable pageable);

	@Query(value = """
			SELECT DISTINCT f.idfactura
			FROM abonados a
			JOIN facturas f ON f.idabonado = a.idabonado
			WHERE f.totaltarifa > 0
			  AND f.feccrea <= :fecha
			  AND (((f.estado = 1 OR f.estado = 2) AND (f.fechacobro >= :fecha OR f.fechacobro IS NULL)) OR f.estado = 3)
			  AND f.fechaconvenio IS NULL
			  AND f.fechaeliminacion IS NULL
			  AND (f.idmodulo = 3 OR f.idmodulo = 4)
			  AND f.idabonado > 0
			  AND (:estado IS NULL OR a.estado = :estado)
			  AND (:idcategoria IS NULL OR a.idcategoria_categorias = :idcategoria)
			  AND (:idruta IS NULL OR a.idruta_rutas = :idruta)
			""", nativeQuery = true)
	List<Long> getCvAbonadoFacturaIds(
			@Param("fecha") LocalDate fecha,
			@Param("estado") Long estado,
			@Param("idcategoria") Long idcategoria,
			@Param("idruta") Long idruta);

	@Query(value = """
			SELECT a.idabonado AS cuenta
			FROM abonados a
			JOIN facturas f ON f.idabonado = a.idabonado
			JOIN rubroxfac rf ON rf.idfactura_facturas = f.idfactura
			WHERE f.totaltarifa > 0
			  AND f.feccrea <= :fecha
			  AND (((f.estado = 1 OR f.estado = 2) AND (f.fechacobro >= :fecha OR f.fechacobro IS NULL)) OR f.estado = 3)
			  AND f.fechaconvenio IS NULL
			  AND f.fechaeliminacion IS NULL
			  AND (f.idmodulo = 3 OR f.idmodulo = 4)
			  AND f.idabonado > 0
			  AND rf.idrubro_rubros NOT IN (79, 5, 165)
			  AND (rf.estado <> 0 OR rf.estado IS NULL)
			  AND (:estado IS NULL OR a.estado = :estado)
			  AND (:idcategoria IS NULL OR a.idcategoria_categorias = :idcategoria)
			  AND (:idruta IS NULL OR a.idruta_rutas = :idruta)
			GROUP BY a.idabonado
			ORDER BY CAST(COALESCE(SUM(ROUND(CAST(rf.cantidad * rf.valorunitario AS numeric), 2)), 0) AS numeric(18,2)) DESC
			""", countQuery = """
			SELECT COUNT(*)
			FROM (
			    SELECT a.idabonado
			    FROM abonados a
			    JOIN facturas f ON f.idabonado = a.idabonado
			    JOIN rubroxfac rf ON rf.idfactura_facturas = f.idfactura
			    WHERE f.totaltarifa > 0
			      AND f.feccrea <= :fecha
			      AND (((f.estado = 1 OR f.estado = 2) AND (f.fechacobro >= :fecha OR f.fechacobro IS NULL)) OR f.estado = 3)
			      AND f.fechaconvenio IS NULL
			      AND f.fechaeliminacion IS NULL
			      AND (f.idmodulo = 3 OR f.idmodulo = 4)
			      AND f.idabonado > 0
			      AND rf.idrubro_rubros NOT IN (79, 5, 165)
			      AND (rf.estado <> 0 OR rf.estado IS NULL)
			      AND (:estado IS NULL OR a.estado = :estado)
			      AND (:idcategoria IS NULL OR a.idcategoria_categorias = :idcategoria)
			      AND (:idruta IS NULL OR a.idruta_rutas = :idruta)
			    GROUP BY a.idabonado
			) sub
			""", nativeQuery = true)
	Page<Long> getCvAbonadoCuentasPage(
			@Param("fecha") LocalDate fecha,
			@Param("estado") Long estado,
			@Param("idcategoria") Long idcategoria,
			@Param("idruta") Long idruta,
			Pageable pageable);

	@Query(value = """
			WITH intereses_por_factura AS (
			    SELECT
			        t.idfactura,
			        CAST(COALESCE(SUM(t.interesapagar), 0) AS numeric(18,2)) AS interes
			    FROM tmpinteresxfac t
			    GROUP BY t.idfactura
			)
			SELECT
			    rf.idfactura_facturas AS factura,
			    c.nombre,
			    c.idcliente,
			    m.descripcion AS modulo,
			    CAST(COALESCE(SUM(ROUND(CAST(rf.cantidad * rf.valorunitario AS numeric), 2)), 0) AS numeric(18,2)) AS total,
			    CAST(COALESCE(MAX(ipf.interes), 0) AS numeric(18,2)) AS interes,
			    CAST(COALESCE(SUM(ROUND(CAST(rf.cantidad * rf.valorunitario AS numeric), 2)), 0) + COALESCE(MAX(ipf.interes), 0) AS numeric(18,2)) AS totaldeuda,
			    f.idabonado AS cuenta,
			    f.feccrea
			FROM rubroxfac rf
			JOIN facturas f ON rf.idfactura_facturas = f.idfactura
			JOIN rubros r ON rf.idrubro_rubros = r.idrubro
			JOIN clientes c ON f.idcliente = c.idcliente
			JOIN modulos m ON f.idmodulo = m.idmodulo
			LEFT JOIN intereses_por_factura ipf ON ipf.idfactura = f.idfactura
			WHERE f.totaltarifa > 0
			  AND f.feccrea <= :fecha
			  AND (((f.estado = 1 OR f.estado = 2) AND (f.fechacobro >= :fecha OR f.fechacobro IS NULL)) OR f.estado = 3)
			  AND (f.idmodulo = 3 OR f.idmodulo = 4)
			  AND f.idabonado = :cuenta
			  AND f.fechaconvenio IS NULL
			  AND f.fechaeliminacion IS NULL
			  AND rf.idrubro_rubros NOT IN (79, 5, 165)
			  AND (rf.estado <> 0 OR rf.estado IS NULL)
			GROUP BY rf.idfactura_facturas, c.nombre, c.idcliente, m.descripcion, f.idabonado, f.feccrea
			ORDER BY total DESC
			""", nativeQuery = true)
	List<CVFacturasNoConsumo> getCvFacturasByAbonado(@Param("cuenta") Long cuenta, @Param("fecha") LocalDate fecha);

	@Query(value = """
			SELECT DISTINCT f.idfactura
			FROM facturas f
			WHERE f.totaltarifa > 0
			  AND f.feccrea <= :fecha
			  AND (((f.estado = 1 OR f.estado = 2) AND (f.fechacobro >= :fecha OR f.fechacobro IS NULL)) OR f.estado = 3)
			  AND (f.idmodulo = 3 OR f.idmodulo = 4)
			  AND f.idabonado = :cuenta
			  AND f.fechaconvenio IS NULL
			  AND f.fechaeliminacion IS NULL
			""", nativeQuery = true)
	List<Long> getCvFacturaIdsByAbonado(@Param("cuenta") Long cuenta, @Param("fecha") LocalDate fecha);

	@Query(value = """
			SELECT DISTINCT f.idfactura
			FROM facturas f
			WHERE f.totaltarifa > 0
			  AND f.feccrea <= :fecha
			  AND (((f.estado = 1 OR f.estado = 2) AND (f.fechacobro >= :fecha OR f.fechacobro IS NULL)) OR f.estado = 3)
			  AND (f.idmodulo = 3 OR f.idmodulo = 4)
			  AND f.idabonado IN (:cuentas)
			  AND f.fechaconvenio IS NULL
			  AND f.fechaeliminacion IS NULL
			""", nativeQuery = true)
	List<Long> getCvFacturaIdsByAbonados(@Param("cuentas") List<Long> cuentas, @Param("fecha") LocalDate fecha);

	/* CONSULTA PARA LAS REMISIONES DE MULTAS HE INTERESES */
	@Query(value = "SELECT f.idfactura, m.descripcion, f.feccrea, SUM(ROUND(CAST(rf.valorunitario * rf.cantidad AS numeric), 2)) AS total " +
			"FROM rubroxfac rf " +
			"JOIN facturas f ON rf.idfactura_facturas = f.idfactura " +
			"JOIN rubros r ON r.idrubro = rf.idrubro_rubros " +
			"JOIN modulos m ON f.idmodulo = m.idmodulo " +
			"JOIN clientes c ON f.idcliente = c.idcliente " +
			"WHERE f.totaltarifa > 0 " +
			"AND f.idcliente = ?1 " +
			"AND ((f.estado IN (1, 2) AND f.fechacobro IS NULL) OR f.estado = 3) " +
			"AND f.fechaeliminacion IS NULL " +
			"AND f.fechaconvenio IS NULL " +
			"AND rf.idrubro_rubros NOT IN (165, 5, 6) " +
			"AND (rf.estado <> 0 OR rf.estado IS NULL) " +
			"AND m.idmodulo IN (3, 4, 27) " +
			"AND f.feccrea <= ?2 " +
			"GROUP BY f.idfactura, m.descripcion, f.feccrea " +
			"ORDER BY m.descripcion ASC", nativeQuery = true)
	public List<Remision> getFacForRemisiones(Long idcliente, LocalDate topefecha);

	@Query(value = "SELECT f.idfactura,f.nrofactura, m.descripcion, f.feccrea, SUM(ROUND(CAST(rf.valorunitario * rf.cantidad AS numeric), 2)) AS total "
			+
			"FROM rubroxfac rf " +
			"JOIN facturas f ON rf.idfactura_facturas = f.idfactura " +
			"JOIN rubros r ON r.idrubro = rf.idrubro_rubros " +
			"JOIN modulos m ON f.idmodulo = m.idmodulo " +
			"JOIN clientes c ON f.idcliente = c.idcliente " +
			"WHERE f.totaltarifa > 0 " +
			"AND f.idcliente = ?1 " +
			"AND f.idabonado = ?2 " +
			"AND ((f.estado IN (1, 2) AND f.fechacobro IS NULL) OR f.estado = 3) " +
			"AND f.fechaeliminacion IS NULL " +
			"AND f.fechaconvenio IS NULL " +
			"AND rf.idrubro_rubros NOT IN (165, 5, 6) " +
			"AND (rf.estado <> 0 OR rf.estado IS NULL) " +
			"AND m.idmodulo IN (3, 4, 27) " +
			"AND f.feccrea <= ?3 " +
			"GROUP BY f.idfactura, m.descripcion, f.feccrea, f.nrofactura " +
			"ORDER BY m.descripcion ASC", nativeQuery = true)
	public List<Remision> getFacForRemisionesAbonados(Long idcliente, Long cuenta, LocalDate topefecha);

	/*
	 * 
	 * 
	 * 
	 * SELECT r.fechacobro, f.idfactura, sum(ROUND(CAST(rf.cantidad * rf.valorunitario AS numeric), 2))
	 * FROM facxrecauda fr
	 * JOIN facturas f ON fr.idfactura = f.idfactura
	 * JOIN recaudacion r ON fr.idrecaudacion = r.idrecaudacion
	 * join rubroxfac rf on fr.idfactura = rf.idfactura_facturas and rf.estado = 1
	 * WHERE f.usuariocobro = 22
	 * AND f.fechacobro = '2024-09-30'
	 * AND CAST(r.fechacobro AS TIME) between'07:30:00' and '11:00:00'
	 * group by f.idfactura, r.fechacobro ;
	 * 
	 * 
	 */

	/*
	 * @Query(value =
	 * "select f.idfactura as factura, c.nombre , sum(ROUND(CAST(rf.cantidad * rf.valorunitario AS numeric), 2)) as total from rubroxfac rf join facturas f on rf.idfactura_facturas = f.idfactura join rubros r on rf.idrubro_rubros = r.idrubro join clientes c on f.idcliente = c.idcliente "
	 * +
	 * "where r.idrubro = ?1 and f.totaltarifa > 0 and f.feccrea <= ?2 and (( (f.estado = 1 or f.estado = 2) and ( f.fechacobro >= ?2 or f.fechacobro is null)) or f.estado = 3 ) "
	 * +
	 * "and f.fechaconvenio is null and f.fechaeliminacion is null group by f.idfactura, c.nombre 	"
	 * , nativeQuery = true)
	 */
	@Query(value = """
						SELECT
			    f.idfactura AS factura,
			    c.nombre AS nombre,
			    SUM(ROUND(CAST(rf.cantidad * rf.valorunitario AS numeric), 2)) AS total,
			    tf.totalFactura
			FROM
			    facturas f
			JOIN clientes c ON f.idcliente = c.idcliente
			JOIN rubroxfac rf ON rf.idfactura_facturas = f.idfactura AND (rf.estado <> 0 OR rf.estado IS NULL)
			JOIN rubros r ON rf.idrubro_rubros = r.idrubro
			JOIN (
			    SELECT rf2.idfactura_facturas, SUM(ROUND(CAST(rf2.cantidad * rf2.valorunitario AS numeric), 2)) AS totalFactura
			    FROM rubroxfac rf2
			    JOIN rubros r2 ON r2.idrubro = rf2.idrubro_rubros
			    WHERE (rf2.estado <> 0 OR rf2.estado IS NULL)
			    GROUP BY rf2.idfactura_facturas
			) tf ON tf.idfactura_facturas = f.idfactura
			WHERE
			    r.idrubro = ?1
			    AND f.totaltarifa > 0
			    AND f.feccrea <= ?2
			    AND (
			        ((f.estado = 1 OR f.estado = 2) AND (f.fechacobro >= ?2 OR f.fechacobro IS NULL))
			        OR f.estado = 3
			    )
			    AND f.fechaconvenio IS NULL
			    AND f.fechaeliminacion IS NULL
				AND rf.idrubro_rubros NOT IN (79, 5, 165)
				AND (rf.estado <> 0 OR rf.estado IS NULL)
			GROUP BY
			    f.idfactura, c.nombre, tf.totalFactura
			ORDER BY total DESC
						""", nativeQuery = true)
	public List<CVFacturasNoConsumo> getCvFacturasByRubro(Long idrubro, LocalDate fecha);

	@Query(value = "select f.idfactura, f.totaltarifa as subtotal from facturas f where f.idabonado = ?1 and (( (f.estado = 1 or f.estado = 2) and f.fechacobro is null) or f.estado = 3 ) and f.fechaconvenio is null and f.fechaeliminacion is null and f.totaltarifa > 0 ORDER BY f.idfactura", nativeQuery = true)
	public List<FacturasSinCobroInter> findFacturasSinCobro(Long cuenta);

	@Query(value = "select f.idfactura, f.totaltarifa as subtotal, c.nombre, c.cedula, a.idabonado as cuenta, a.direccionubicacion, f.formapago, f.idmodulo, m.descripcion AS modulo, CASE WHEN f.idmodulo = 4 THEN e.feccrea ELSE f.feccrea END AS feccrea, f.fechatransferencia as fectransferencia "
			+
			"from facturas f " +
			"join clientes c on c.idcliente = f.idcliente " +
			"left join modulos m on m.idmodulo = f.idmodulo " +
			"join abonados a on a.idabonado = f.idabonado " +
			"left join lecturas l on l.idfactura = f.idfactura " +
			"left join emisiones e on e.idemision = l.idemision " +
			"where f.idabonado = ?1 and (( (f.estado = 1 or f.estado = 2) and f.fechacobro is null) or f.estado = 3 ) and f.fechaconvenio is null and f.fechaeliminacion is null and f.totaltarifa > 0 "
			+
			"ORDER BY CASE WHEN f.idmodulo = 4 THEN e.feccrea ELSE f.feccrea END, f.idfactura", nativeQuery = true)
	public List<FacturasSinCobroInter> findSincobroDatos(Long cuenta);

	@Query(value = """
			WITH factura_actual AS (
			  SELECT COALESCE(e.feccrea, f.feccrea) AS fecha_emision
			  FROM facturas f
			  LEFT JOIN lecturas l ON l.idfactura = f.idfactura
			  LEFT JOIN emisiones e ON e.idemision = l.idemision
			  WHERE f.idfactura = :idfactura
			  LIMIT 1
			)
			SELECT DISTINCT f.idfactura
			FROM facturas f
			LEFT JOIN lecturas l ON l.idfactura = f.idfactura
			LEFT JOIN emisiones e ON e.idemision = l.idemision
			CROSS JOIN factura_actual actual
			WHERE f.idabonado = :idabonado
			  AND f.idmodulo IN (3, 4)
			  AND f.idfactura <> :idfactura
			  AND f.totaltarifa > 0
			  AND f.fechaeliminacion IS NULL
			  AND f.fechaanulacion IS NULL
			  AND f.fechaconvenio IS NULL
			  AND COALESCE(f.pagado, 0) = 0
			  AND ((f.estado IN (1, 2) AND f.fechacobro IS NULL) OR f.estado = 3)
			  AND DATE_TRUNC('month', COALESCE(e.feccrea, f.feccrea))
			      < DATE_TRUNC('month', actual.fecha_emision)
			ORDER BY f.idfactura
			""", nativeQuery = true)
	List<Long> findFacturasConsumoPendientesDePeriodosAnteriores(
			@Param("idabonado") Long idabonado,
			@Param("idfactura") Long idfactura);

	/*
	 * obtener todas las facturas que estan sin cobrar para calcularles el interes
	 * mensualmente y guardarlas en tmpintresxfac
	 */
	@Query(value = """
			select
				f.idfactura
			from
				facturas f
			where
				f.totaltarifa > 0
				and (
				(f.estado = 1
					or f.estado = 2)
				and (f.fechacobro is null)
					or f.estado = 3)
				and f.fechaconvenio is null
				and COALESCE(f.swinteres, false) = false
				and f.fechaeliminacion is null
			""", nativeQuery = true)
	public List<FacSinCobrar> getIdsFromFacturasSincobrar();

	/*
	 * 
	 * select
	 * a.idabonado ,
	 * sum(ROUND(CAST(rf.cantidad * rf.valorunitario AS numeric), 2)),
	 * count(f) as facturas
	 * from
	 * facturas f
	 * join rubroxfac rf on
	 * f.idfactura = rf.idfactura_facturas and rf.estado = 1
	 * join abonados a on
	 * a.idabonado = f.idabonado
	 * join rutas r on r.idruta = a.idruta_rutas
	 * where a.idruta_rutas =2 and
	 * f.idabonado > 0 and (( (f.estado = 1 or f.estado = 2) and f.fechacobro is
	 * null) or f.estado = 3 ) and f.fechaconvenio is null and f.fechaeliminacion is
	 * null
	 * group by
	 * a.idabonado
	 */
	@Query(value = """
			SELECT
			     f.idfactura,
			     f.nrofactura,
			     f.fechacobro,
			     u.nomusu,
			     f.idabonado,
			     c.nombre,
			     c.cedula,
			     c.email,
			     c.direccion,
			     c.telefono,
			     t.codigo
			 FROM facturas f
			 JOIN usuarios u ON f.usuariocobro = u.idusuario
			 JOIN clientes c ON f.idcliente = c.idcliente
			 JOIN tpidentifica t ON c.idtpidentifica_tpidentifica = t.idtpidentifica
			 WHERE f.idfactura = ?1
			 AND f.pagado <> 0
			""", nativeQuery = true)
	Fecfactura forFecfactura(Long idfactura);

	@Query(value = """
			    SELECT
			      f.idfactura                               AS id,
			      SUM(ROUND(CAST(rf.cantidad * rf.valorunitario AS numeric), 2))       AS suma,
			      f.formapago                               AS formaPago,
			      CASE
			        WHEN f.formapago = 4 THEN f.fechatransferencia
			        ELSE e.feccrea
			      END                                       AS fecCrea,
			      f.fechatransferencia                      AS fecTransfer
			    FROM facturas f
			    JOIN rubroxfac  rf ON rf.idfactura_facturas = f.idfactura AND (rf.estado <> 0 OR rf.estado IS NULL)
			    JOIN rubros r ON r.idrubro = rf.idrubro_rubros
			    JOIN lecturas   l  ON l.idfactura           = f.idfactura
			    JOIN emisiones  e  ON e.idemision           = l.idemision
			    WHERE f.totaltarifa > 0
			      AND (
			            (f.estado IN (1,2) AND f.fechacobro IS NULL)
			            OR f.estado = 3
			          )
			      AND f.fechaconvenio   IS NULL
			      AND COALESCE(f.swinteres, false) = false
			      AND f.fechaeliminacion IS NULL
			      AND (rf.estado <> 0 OR rf.estado IS NULL)
			    GROUP BY
			      f.idfactura, f.formapago, e.feccrea, f.fechatransferencia
			""", nativeQuery = true)
	List<FacLite> getSinCobrarLite();

	@Query(value = """
			SELECT
			  f.idfactura AS id,
			  SUM(CASE WHEN f.idmodulo = 27 AND rf.idrubro_rubros = 5 THEN 0 ELSE ROUND(CAST(rf.cantidad * rf.valorunitario AS numeric), 2) END) AS suma,
			  CASE WHEN f.idmodulo = 27 THEN 1 ELSE f.formapago END AS formaPago,
			  CASE
			    WHEN f.idmodulo = 27 THEN COALESCE(cuota.fecha, f.feccrea)
			    WHEN f.formapago = 4 THEN f.fechatransferencia
			    ELSE COALESCE(e.feccrea, f.feccrea)
			  END AS fecCrea,
			  f.fechatransferencia AS fecTransfer
			FROM facturas f
			LEFT JOIN (SELECT idfactura, MIN(feccrea) AS fecha FROM cuotas GROUP BY idfactura) cuota ON cuota.idfactura = f.idfactura
			JOIN rubroxfac rf ON rf.idfactura_facturas = f.idfactura
			  AND (rf.estado <> 0 OR rf.estado IS NULL)
			LEFT JOIN lecturas l ON l.idfactura = f.idfactura
			LEFT JOIN emisiones e ON e.idemision = l.idemision
			WHERE f.idfactura IN (:ids)
			  AND f.totaltarifa > 0
			  AND ((f.estado IN (1, 2) AND f.fechacobro IS NULL) OR f.estado = 3)
			  AND f.fechaconvenio IS NULL
			  AND COALESCE(f.swinteres, false) = false
			  AND f.fechaeliminacion IS NULL
			GROUP BY f.idfactura, f.formapago, e.feccrea, f.feccrea, f.fechatransferencia, cuota.fecha
			""", nativeQuery = true)
	List<FacLite> getSinCobrarLiteByIds(@Param("ids") List<Long> ids);

	@Query(value = """
			WITH abonados_ruta AS (
			  SELECT a.idabonado AS cuenta, c.nombre, c.cedula
			  FROM rutas r
			  JOIN abonados a ON r.idruta = a.idruta_rutas
			  JOIN clientes c ON c.idcliente = a.idresponsable
			  WHERE r.idruta = ?1
			),
			facturas_filtradas AS (
			  SELECT DISTINCT a.idabonado, f.idfactura
			  FROM rutas r
			  JOIN abonados a ON r.idruta = a.idruta_rutas
			  JOIN lecturas l ON a.idabonado = l.idabonado_abonados
			  JOIN facturas f ON f.idfactura = l.idfactura
			  WHERE r.idruta = ?1
			    AND ( ((f.estado IN (1, 2)) AND f.fechacobro IS NULL) OR f.estado = 3 )
			    AND f.fechaconvenio IS NULL
			    AND f.fechaeliminacion IS NULL
			    AND f.totaltarifa > 0
			    AND f.feccrea <= CURRENT_DATE
			),
			rubros_por_factura AS (
			  SELECT
			    rf.idfactura_facturas AS idfactura,
			    CAST(SUM(ROUND(CAST(rf.cantidad * rf.valorunitario AS numeric), 2)) AS numeric(18,2)) AS subtotal
			  FROM rubroxfac rf
			  JOIN rubros r ON r.idrubro = rf.idrubro_rubros
			  WHERE (rf.estado <> 0 OR rf.estado IS NULL)
			  GROUP BY rf.idfactura_facturas
			),
			intereses_por_factura AS (
			  SELECT
			    t.idfactura,
			    CAST(COALESCE(SUM(t.interesapagar), 0) AS numeric(18,2)) AS intereses
			  FROM tmpinteresxfac t
			  GROUP BY t.idfactura
			)
			SELECT
			  ar.cuenta,
			  ar.nombre,
			  ar.cedula,
			  CAST(COUNT(ff.idfactura) AS int)                                         AS num_facturas,
			  CAST(COALESCE(SUM(rpf.subtotal), 0) AS numeric(18,2))                     AS subtotal,
			  CAST(COALESCE(SUM(ipf.intereses), 0) AS numeric(18,2))                    AS intereses,
			  CAST(COALESCE(SUM(rpf.subtotal),0) + COALESCE(SUM(ipf.intereses),0)
			       AS numeric(18,2))                                                    AS total
			FROM abonados_ruta ar
			LEFT JOIN facturas_filtradas    ff  ON ff.idabonado = ar.cuenta
			LEFT JOIN rubros_por_factura    rpf ON rpf.idfactura = ff.idfactura
			LEFT JOIN intereses_por_factura ipf ON ipf.idfactura = ff.idfactura
			GROUP BY ar.cuenta, ar.nombre, ar.cedula
			ORDER BY ar.cuenta ASC
			""", nativeQuery = true)
	List<FacturasSinCobroInter> findDeudasOfAbonadosByRutas(Long idruta);

	@Modifying
	@Transactional
	@Query(value = """
			  UPDATE facturas
			  SET idcliente = :masterId
			  WHERE idcliente = :dupId
			""", nativeQuery = true)
	void reasignarCliente(@Param("dupId") Long dupId,
			@Param("masterId") Long masterId);

	@Query(value = "select * from facturas f where f.idcliente = ?1 and f.pagado = 0", nativeQuery = true)
	public List<Facturas> findSincobroToMerge(Long idcliente);

	@Query(value = """
						select
				idfactura, feccrea
			from
				facturas f
			where
				f.totaltarifa > 0
				and f.idabonado = ?1
				and (
					((f.estado = 1 or f.estado = 2) and f.fechacobro is null)
					or f.estado = 3
				)
				and f.fechaconvenio is null
				and f.fechaanulacion is null
				and f.fechaeliminacion is null
				and (f.fechacobro is null or f.fechacobro <> ?2)
				and (f.idmodulo = 3
					or f.idmodulo = 4)
			order by
				f.idfactura
					""", nativeQuery = true)
	public List<FacturasSinCobroInter> calcularPendientesDeAbonados(Long cuenta,
			LocalDate d, LocalDate h);

	@Query(value = """
						select
				idfactura
			from
				facturas f
			where
				f.totaltarifa > 0
				and f.idabonado = ?1
				and (
					((f.estado = 1 or f.estado = 2) and f.fechacobro is null)
					or f.estado = 3
				)
				and f.fechaconvenio is null
				and f.fechaanulacion is null
				and f.fechaeliminacion is null
				and (f.fechacobro is null or f.fechacobro <> ?2)
				and (f.idmodulo = 3
					or f.idmodulo = 4)
			order by
				f.idfactura
					""", nativeQuery = true)
	public List<Long> _calcularPendientesDeAbonados(Long cuenta,
			LocalDate d, LocalDate h);

	@Query(value = """
			SELECT
				l.idabonado_abonados as cuenta,
				l.idfactura
				FROM lecturas l
				JOIN rubroxfac r
				ON r.idfactura_facturas = l.idfactura and (r.estado <> 0 OR r.estado IS NULL)
				JOIN rubros rb
				ON rb.idrubro = r.idrubro_rubros
				WHERE l.idemision = ?1
				AND r.idrubro_rubros IN (6, 1011)
				GROUP BY l.idabonado_abonados, l.idfactura
				HAVING
				COUNT(DISTINCT r.idrubro_rubros) = 2
				ORDER BY l.idabonado_abonados, l.idfactura;
			""", nativeQuery = true)
	List<FacturasSinCobroInter> findBothMultas(Long emision);

	@Query(value = """
					SELECT f.idfactura,
				f.nrofactura,
				c.nombre,
				u.nomusu,
				f.fechacobro,
				fc.descripcion,
				e.emision,
				l.idabonado_abonados,
				sum( ROUND(CAST(rf.cantidad * rf.valorunitario AS numeric), 2))
			FROM lecturas l
				join facturas f ON
				 l.idfactura = f.idfactura
				join emisiones e ON
				 l.idemision = e.idemision
				join rubroxfac rf ON
				 l.idfactura = rf.idfactura_facturas and (rf.estado <> 0 OR rf.estado IS NULL)
				join rubros r ON
				 r.idrubro = rf.idrubro_rubros
				join usuarios u ON
				 f.usuariocobro = u.idusuario
				join formacobro fc ON
				 f.formapago = fc.idformacobro
				 join clientes c ON
				 l.idresponsable = c.idcliente
			WHERE
				 l.idemision = ?1
				 AND f.pagado = 1
				 AND (rf.estado <> 0 OR rf.estado IS NULL)
			GROUP BY f.idfactura,
				e.emision,
				l.idabonado_abonados,
				u.nomusu,
				fc.descripcion,
				c.nombre
			ORDER BY f.fechacobro ASC
					""", nativeQuery = true)

	List<FacturasProjection> findFacturasCobradasByEmision(Long idemision);

	@Query(value = """
			select f.*
			from facturas f
			join lecturas l on l.idfactura = f.idfactura
			where l.idemision = :idemision
			order by f.idfactura
			""", nativeQuery = true)
	List<Facturas> findFacturasByEmision(@Param("idemision") Long idemision);

	@Query(value = """
			select count(*)
			from facturas f
			join lecturas l on l.idfactura = f.idfactura
			where l.idemision = :idemision
			  and coalesce(f.pagado, 0) <> 0
			""", nativeQuery = true)
	long countFacturasCobradasByEmision(@Param("idemision") Long idemision);

}






