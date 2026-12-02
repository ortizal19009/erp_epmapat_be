package com.epmapat.erp_epmapat.servicio;

import java.math.BigDecimal;
import java.text.SimpleDateFormat;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.transaction.Transactional;
import javax.persistence.EntityManager;
import javax.persistence.PersistenceContext;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import com.epmapat.erp_epmapat.DTO.FecFacturaGestionFiltroDto;
import com.epmapat.erp_epmapat.interfaces.DefinirProjection;
import com.epmapat.erp_epmapat.interfaces.FacIntereses;
import com.epmapat.erp_epmapat.interfaces.FecFacturaGestionProjection;
import com.epmapat.erp_epmapat.interfaces.Fecfactura;
import com.epmapat.erp_epmapat.modelo.Facturas;
import com.epmapat.erp_epmapat.modelo.Fec_factura;
import com.epmapat.erp_epmapat.modelo.Fec_factura_detalles;
import com.epmapat.erp_epmapat.modelo.Fec_factura_detalles_impuestos;
import com.epmapat.erp_epmapat.modelo.Fec_factura_pagos;
import com.epmapat.erp_epmapat.interfaces.LecturaFacturaFec;
import com.epmapat.erp_epmapat.modelo.Rubroxfac;
import com.epmapat.erp_epmapat.repositorio.FacturasR;
import com.epmapat.erp_epmapat.repositorio.Fec_facturaR;
import com.epmapat.erp_epmapat.repositorio.Fec_factura_detallesR;
import com.epmapat.erp_epmapat.repositorio.Fec_factura_detalles_impuestosR;
import com.epmapat.erp_epmapat.repositorio.Fec_factura_pagosR;
import com.epmapat.erp_epmapat.repositorio.LecturasR;
import com.epmapat.erp_epmapat.repositorio.RubroxfacR;
import com.epmapat.erp_epmapat.repositorio.administracion.DefinirR;
import com.epmapat.erp_epmapat.sri.interfaces.fecFacturaDatos;

@Service
public class Fec_facturaService {
   private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
   // Tipo de comprobante: Factura = "01"
   private static final String TIPO_COMPROBANTE_FACTURA = "01";
   private static final String CODIGO_IMPUESTO_IVA = "2";
   private static final String CODIGO_PORCENTAJE_IVA_0 = "0";
   private static final String CODIGO_PORCENTAJE_IVA_12 = "2";
   private static final String CODIGO_PORCENTAJE_IVA_14 = "3";
   private static final String CODIGO_PORCENTAJE_IVA_15 = "4";
   private static final DateTimeFormatter DDMMYYYY = DateTimeFormatter.ofPattern("ddMMyyyy");
   private static final int MAX_INTENTOS_AUTORIZACION = 10;
   private static final long DETALLE_RUBRO_FACTOR = 1_000_000L;
   private static final long IMPUESTO_RUBRO_FACTOR = 10_000_000_000_000L;
   private static final long RUBRO_INTERES_ID = 5L;
   private static final Pattern XML_AUTORIZADO_ENVELOPE = Pattern.compile(
         "(?is)<xmlAutorizado>(.*?)</xmlAutorizado>");
   @Autowired
   private Fec_facturaR dao;
   @Autowired
   private FacturasR facturasR;
   @Autowired
   private RubroxfacR rubroxfacR;
   @Autowired
   private DefinirR definirR;
   @Autowired
   private LecturasR lecturasR;
   @Autowired
   private Fec_factura_detallesR fecFacturaDetallesR;
   @Autowired
   private Fec_factura_detalles_impuestosR fecFacturaDetallesImpuestosR;
   @Autowired
   private Fec_factura_pagosR fecFacturaPagosR;
   @Autowired
   private RestTemplate restTemplate;
   @PersistenceContext
   private EntityManager entityManager;
   @Autowired
   private FecFacturaLogService logService;

   @Value("${sri.microservice.base-url:http://192.168.0.33:9096}")
   private String sriMicroserviceBaseUrl;

   public List<Fec_factura> findAll() {
      return dao.findAll();
   }

   public List<Fec_factura> findByEstado(String estado, Long limit) {
      return dao.findByEstado(estado, limit);
   }

   public List<Fec_factura> findByCuenta(String referencia) {
      return dao.findByCuenta(referencia);
   }

   public List<Fec_factura> findByNombreCliente(String cliente) {
      return dao.findByNombreCliente(cliente);
   }

   public List<Fec_factura> findByFechaEmisionAndEstados(LocalDateTime desde, LocalDateTime hastaExclusive) {
      return dao.findByFechaEmisionAndEstados(desde, hastaExclusive);
   }

   public List<FecFacturaGestionProjection> buscarGestion(FecFacturaGestionFiltroDto filtro) {
      Integer limit = filtro.getLimit() == null || filtro.getLimit() <= 0 ? 300 : filtro.getLimit();
      return dao.buscarGestion(
            clean(filtro.getNumeroFactura()),
            clean(filtro.getClaveAcceso()),
            clean(filtro.getEstadoSri()),
            clean(filtro.getCliente()),
            clean(filtro.getIdentificacion()),
            clean(filtro.getEstablecimiento()),
            clean(filtro.getPuntoEmision()),
            filtro.getIdusuario(),
            digits(filtro.getSecuencialDesde()),
            digits(filtro.getSecuencialHasta()),
            clean(filtro.getFechaDesde()),
            clean(filtro.getFechaHasta()),
            clean(filtro.getEmailEstado()),
            filtro.getSwmail(),
            filtro.getMailIntentos(),
            clean(filtro.getMailError()),
            filtro.getSoloFallidos(),
            limit);
   }

   public <S extends Fec_factura> S save(S entity) {
      return dao.save(entity);
   }

   public Optional<Fec_factura> findById(Long id) {
      return dao.findById(id);
   }

   public fecFacturaDatos getNroFactura(Long idfactura) {
      return dao.getNroFactura(idfactura);
   }

   // CREAR LAS FACTURAS
   @Transactional
   public Map<String, Object> generarFecFactura(Long idfactura) {
      Map<String, Object> response = new HashMap<>();
      Fecfactura factura = facturasR.forFecfactura(idfactura);
      if (factura == null) {
         throw new org.springframework.web.server.ResponseStatusException(
               org.springframework.http.HttpStatus.UNPROCESSABLE_ENTITY,
               "No se encontraron datos de origen para generar la factura electrónica " + idfactura);
      }
      Fec_factura fecFactura = dao.findById(idfactura).orElseGet(Fec_factura::new);
      DefinirProjection definir = definirR.findDefinirWithoutFirma(1L);
      if (definir == null) {
         throw new org.springframework.web.server.ResponseStatusException(
               org.springframework.http.HttpStatus.UNPROCESSABLE_ENTITY,
               "No existe la configuración del emisor para generar la factura electrónica");
      }
      String concepto = "OTROS SERVICIOS";
      if (factura.getNrofactura() == null || factura.getNrofactura().isEmpty()) {
         response.put("message", "No se encontro el numero de factura" + idfactura);
         return response;
      }
      String[] partes = separarCodigo(factura.getNrofactura());
      String establecimiento = partes[0]; // 001
      String puntoEmision = partes[1]; // 013
      String secuencial = partes[2]; // 000022233

      LecturaFacturaFec lectura = lecturasR.findDatosFecByFactura(idfactura);
      float m3 = 0;
      if (lectura != null) {
         SimpleDateFormat sdf = new SimpleDateFormat("MMMM yyyy", new Locale("es", "ES"));
         Date fecemision = lectura.getFechaemision();
         String fechaFormateada = fecemision != null ? sdf.format(fecemision) : "sin fecha";
         m3 = (lectura.getLecturaactual() != null ? lectura.getLecturaactual() : 0F)
               - (lectura.getLecturaanterior() != null ? lectura.getLecturaanterior() : 0F);
         concepto = "M3: " + m3 + " Emision: " + fechaFormateada + " Nro medidor: "
               + (lectura.getNromedidor() != null ? lectura.getNromedidor() : "sin medidor");

      }
      fecFactura.setConcepto(concepto);
      limpiarEstructuraFacturaElectronica(idfactura);
      // BUILD FECFACTURA
      fecFactura.setIdfactura(factura.getIdfactura());
      fecFactura.setDireccionestablecimiento(definir.getDirmatriz());
      fecFactura.setEmailcomprador(factura.getEmail());
      fecFactura.setRecaudador(factura.getNomusu());
      fecFactura.setFechaemision(LocalDateTime.now());
      fecFactura.setEstablecimiento(establecimiento);
      fecFactura.setPuntoemision(puntoEmision);
      fecFactura.setSecuencial(secuencial);
      fecFactura.setRazonsocialcomprador(factura.getNombre());
      fecFactura.setIdentificacioncomprador(factura.getCedula());
      fecFactura.setTelefonocomprador(factura.getTelefono());
      fecFactura.setTipoidentificacioncomprador(factura.getCodigo());
      fecFactura.setReferencia(factura.getIdabonado());
      fecFactura.setDireccioncomprador(factura.getDireccion());
      fecFactura.setClaveacceso(generarClaveAcceso(fecFactura, definir));
      fecFactura.setEstado("I");
      fecFactura.setXmlautorizado(null);
      fecFactura.setErrores(null);
      fecFactura.setIntentosAutorizacion(0);
      fecFactura.setFechaUltimoIntento(null);
      fecFactura.setFechaAutorizacion(null);
      fecFactura.setMailEnviado(Boolean.FALSE);
      fecFactura.setMailIntentos(0);
      fecFactura.setMailError(null);
      fecFactura.setEmailEstado("NO_ENVIADO");
      fecFactura.setFechaReenvio(null);
      dao.save(fecFactura);
      generarFecFacturaDetalles(idfactura);
      generarFecFacturaPagos(idfactura, (long) m3);
      response.put("idfactura", idfactura);
      response.put("claveacceso", fecFactura.getClaveacceso());
      response.put("estado", fecFactura.getEstado());
      response.put("validacionSri", construirValidacionSri(idfactura));
      response.put("message", "Factura electronica generada correctamente");
      return response;
   }

   @Transactional
   public Map<String, Object> asegurarFecFactura(Long idfactura) {
      return generarFecFactura(idfactura);
   }

   public List<Fec_factura> findPendientesAutorizacion(int limit) {
      return dao.findPendientesAutorizacion(MAX_INTENTOS_AUTORIZACION, limit);
   }

   public List<Fec_factura> findListasParaCorreo(int limit) {
      return dao.findListasParaCorreo(limit);
   }

   public Fec_factura marcarPendienteAutorizacion(Fec_factura factura, String motivo) {
      factura.setEstado("P");
      factura.setErrores(motivo);
      factura.setFechaUltimoIntento(LocalDateTime.now());
      Fec_factura actualizada = dao.save(factura);
      logService.registrar(factura.getIdfactura(), "P", motivo);
      return actualizada;
   }

   public Fec_factura registrarAutorizacionRecuperada(Fec_factura factura, String xmlAutorizado) {
      factura.setXmlautorizado(xmlAutorizado);
      factura.setEstado("X");
      factura.setErrores(null);
      factura.setFechaAutorizacion(LocalDateTime.now());
      factura.setFechaUltimoIntento(LocalDateTime.now());
      Fec_factura actualizada = dao.save(factura);
      logService.registrar(factura.getIdfactura(), "X", "XML autorizado recuperado correctamente");
      return actualizada;
   }

   public Fec_factura incrementarIntentoAutorizacion(Fec_factura factura, String motivo) {
      int intentos = factura.getIntentosAutorizacion() == null ? 0 : factura.getIntentosAutorizacion();
      intentos++;
      factura.setIntentosAutorizacion(intentos);
      factura.setFechaUltimoIntento(LocalDateTime.now());
      factura.setErrores(motivo);
      factura.setEstado(intentos >= MAX_INTENTOS_AUTORIZACION ? "E" : "P");
      Fec_factura actualizada = dao.save(factura);
      logService.registrar(factura.getIdfactura(), factura.getEstado(), motivo + " (intento " + intentos + ")");
      return actualizada;
   }

   public Fec_factura marcarCorreoEnviado(Fec_factura factura) {
      factura.setMailEnviado(Boolean.TRUE);
      if ("O".equals(String.valueOf(factura.getEstado()))) {
         factura.setEstado("A");
      }
      factura.setErrores(null);
      factura.setEmailEstado("ENVIADO");
      factura.setMailError(null);
      factura.setMailIntentos(factura.getMailIntentos() == null ? 1 : factura.getMailIntentos());
      factura.setFechaReenvio(LocalDateTime.now());
      return dao.save(factura);
   }

   public Fec_factura marcarErrorPostAutorizacion(Fec_factura factura, String motivo) {
      factura.setErrores(motivo);
      factura.setEstado("E");
      factura.setMailError(motivo);
      factura.setEmailEstado("ERROR_ENVIO");
      return dao.save(factura);
   }

   public Optional<Fec_factura> recuperarXmlAutorizado(Long idfactura) {
      Fec_factura factura = dao.findById(idfactura).orElseThrow(() ->
            new IllegalArgumentException("No existe fec_factura para idfactura=" + idfactura));
      return recuperarXmlAutorizado(factura);
   }

   public Optional<Fec_factura> recuperarXmlAutorizado(Fec_factura factura) {
      if (factura == null || factura.getClaveacceso() == null || factura.getClaveacceso().isBlank()) {
         if (factura != null) {
            marcarPendienteAutorizacion(factura, "La factura no tiene clave de acceso para consultar el SRI");
         }
         return Optional.empty();
      }

      try {
         String url = UriComponentsBuilder.fromHttpUrl(sriMicroserviceBaseUrl)
               .pathSegment("api", "v1", "autorizacion", factura.getClaveacceso().trim(), "xml")
               .toUriString();
         HttpHeaders headers = new HttpHeaders();
         headers.setAccept(List.of(MediaType.APPLICATION_JSON));
         String respuestaSri = restTemplate.exchange(url, HttpMethod.GET,
               new HttpEntity<Void>(headers), String.class).getBody();
         String xml = extraerXmlAutorizadoRespuestaSri(respuestaSri);
         if (xml == null || xml.isBlank()) {
            marcarPendienteAutorizacion(factura, "SRI sin XML autorizado disponible todavia");
            return Optional.empty();
         }
         return Optional.of(registrarAutorizacionRecuperada(factura, xml));
      } catch (Exception e) {
         incrementarIntentoAutorizacion(factura, "No fue posible recuperar XML autorizado: " + e.getMessage());
         return Optional.empty();
      }
   }

   private String extraerXmlAutorizadoRespuestaSri(String respuestaSri) {
      if (respuestaSri == null || respuestaSri.isBlank()) {
         return "";
      }

      String respuesta = respuestaSri.trim();
      if (respuesta.startsWith("{")) {
         try {
            JsonNode payload = OBJECT_MAPPER.readTree(respuesta);
            JsonNode xmlAutorizado = payload.path("xmlAutorizado");
            if (xmlAutorizado.isTextual()) {
               return normalizarXmlAutorizado(xmlAutorizado.asText());
            }
         } catch (Exception ignored) {
            // Algunas versiones del servicio SRI serializan el Map como etiquetas XML.
         }
      }

      Matcher matcher = XML_AUTORIZADO_ENVELOPE.matcher(respuesta);
      if (matcher.find()) {
         return normalizarXmlAutorizado(matcher.group(1));
      }

      return normalizarXmlAutorizado(respuesta);
   }

   private String normalizarXmlAutorizado(String valor) {
      if (valor == null || valor.isBlank()) {
         return "";
      }

      String xml = valor.trim();
      if (xml.startsWith("<![CDATA[") && xml.endsWith("]]>")) {
         xml = xml.substring(9, xml.length() - 3).trim();
      }
      // Solo decodificar el envoltorio escapado. El XML firmado debe conservar sus entidades.
      if (xml.startsWith("&lt;")) {
         xml = xml
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#34;", "\"")
            .replace("&apos;", "'")
            .replace("&amp;", "&");
      }

      int inicio = xml.indexOf("<?xml");
      if (inicio < 0) {
         inicio = xml.indexOf("<factura");
      }
      if (inicio < 0) {
         inicio = xml.indexOf("<autorizacion");
      }
      return inicio >= 0 ? xml.substring(inicio).trim() : "";
   }

   private void limpiarEstructuraFacturaElectronica(Long idfactura) {
      List<Long> detalleIds = fecFacturaDetallesR.findByIdfactura(idfactura).stream()
            .map(Fec_factura_detalles::getIdfacturadetalle)
            .filter(Objects::nonNull)
            .collect(Collectors.toList());

      if (!detalleIds.isEmpty()) {
         fecFacturaDetallesImpuestosR.deleteByIdfacturadetalleIn(detalleIds);
      }

      fecFacturaDetallesR.deleteByIdfactura(idfactura);
      fecFacturaPagosR.deleteByIdfactura(idfactura);
      entityManager.flush();
      entityManager.clear();
   }

   // CREAR FACTURA DETALLE
   public void _generarFecFacturaDetalles(Long idfactura) {
      Fec_factura_detalles fecFacturaDetalles = new Fec_factura_detalles();
      List<Rubroxfac> rxf = rubroxfacR.findByIdfactura(idfactura);
      fecFacturaDetalles.setIdfactura(idfactura);
      fecFacturaDetalles.setDescuento(BigDecimal.valueOf(0));
      rxf.forEach(item -> {
         String idfacdetalle = String.valueOf(idfactura + "" + item.getIdrubro_rubros().getIdrubro());
         fecFacturaDetalles.setIdfacturadetalle(Long.valueOf(idfacdetalle));
         fecFacturaDetalles.setCodigoprincipal(String.valueOf(item.getIdrubro_rubros().getIdrubro()));
         fecFacturaDetalles.setCantidad(BigDecimal.valueOf(item.getCantidad()));
         fecFacturaDetalles.setPreciounitario(item.getValorunitario());
         fecFacturaDetalles.setDescripcion(item.getIdrubro_rubros().getDescripcion());
         fecFacturaDetallesR.save(fecFacturaDetalles);
         _generarFecFacturaDetallesImpuestos(item, Long.valueOf(idfacdetalle));
      });
   }

   public void _generarFecFacturaDetallesImpuestos(Rubroxfac rxf, Long idfecfacturadetalle) {
      Fec_factura_detalles_impuestos fecFacturaDetallesImpuestos = new Fec_factura_detalles_impuestos();
      String idfacdetalleimpuestos = String.valueOf(rxf.getIdrubro_rubros().getIdrubro() + "" + idfecfacturadetalle);
      fecFacturaDetallesImpuestos.setIdfacturadetalleimpuestos(Long.valueOf(idfacdetalleimpuestos));
      fecFacturaDetallesImpuestos.setIdfacturadetalle(idfecfacturadetalle);
      fecFacturaDetallesImpuestos.setCodigoimpuesto("2");
      fecFacturaDetallesImpuestos.setCodigoporcentaje("0");
      fecFacturaDetallesImpuestos.setBaseimponible(rxf.getValorunitario());
      fecFacturaDetallesImpuestosR.save(fecFacturaDetallesImpuestos);

   }

   // CREAR FACTURA DETALLE
   public void __generarFecFacturaDetalles(Long idfactura) {

      List<Rubroxfac> rxf = rubroxfacR.findByIdfactura(idfactura);

      // --- 1) Separar rubros 1006/1007 para consolidar ---
      Set<Long> rubrosConsolidar = Set.of(1006L, 1007L);

      List<Rubroxfac> aConsolidar = rxf.stream()
            .filter(x -> x.getIdrubro_rubros() != null
                  && x.getIdrubro_rubros().getIdrubro() != null
                  && rubrosConsolidar.contains(x.getIdrubro_rubros().getIdrubro()))
            .toList();

      List<Rubroxfac> normales = rxf.stream()
            .filter(x -> x.getIdrubro_rubros() == null
                  || x.getIdrubro_rubros().getIdrubro() == null
                  || !rubrosConsolidar.contains(x.getIdrubro_rubros().getIdrubro()))
            .toList();

      // --- 2) Guardar los rubros normales (sin 1006/1007) ---
      for (Rubroxfac item : normales) {

         Fec_factura_detalles fecFacturaDetalles = new Fec_factura_detalles(); // âœ… nuevo objeto por item
         fecFacturaDetalles.setIdfactura(idfactura);
         fecFacturaDetalles.setDescuento(BigDecimal.ZERO);

         String idfacdetalle = String.valueOf(idfactura + "" + item.getIdrubro_rubros().getIdrubro());

         fecFacturaDetalles.setIdfacturadetalle(Long.valueOf(idfacdetalle));
         fecFacturaDetalles.setCodigoprincipal(String.valueOf(item.getIdrubro_rubros().getIdrubro()));
         fecFacturaDetalles.setCantidad(BigDecimal.valueOf(item.getCantidad())); // tu cantidad
         fecFacturaDetalles.setPreciounitario(item.getValorunitario());
         fecFacturaDetalles.setDescripcion(item.getIdrubro_rubros().getDescripcion());

         fecFacturaDetallesR.save(fecFacturaDetalles);

         generarFecFacturaDetallesImpuestos(item, Long.valueOf(idfacdetalle));
      }

      // --- 3) Guardar el consolidado 1006+1007 como 1004 ---
      if (!aConsolidar.isEmpty()) {

         BigDecimal suma = aConsolidar.stream()
               .map(Rubroxfac::getValorunitario)
               .filter(v -> v != null)
               .reduce(BigDecimal.ZERO, BigDecimal::add);

         Fec_factura_detalles detConsolidado = new Fec_factura_detalles();
         detConsolidado.setIdfactura(idfactura);
         detConsolidado.setDescuento(BigDecimal.ZERO);

         // âœ… rubro resultante: 1004
         Long rubroFinal = 1004L;

         String idfacdetalle = String.valueOf(idfactura + "" + rubroFinal);
         Long idDetalle = Long.valueOf(idfacdetalle);

         detConsolidado.setIdfacturadetalle(idDetalle);
         detConsolidado.setCodigoprincipal(String.valueOf(rubroFinal));
         detConsolidado.setCantidad(BigDecimal.ONE); // âœ… cantidad = 1
         detConsolidado.setPreciounitario(suma); // âœ… precioUnitario sumado
         detConsolidado.setDescripcion("ConservaciÃ³n de fuentes"); // âœ…

         fecFacturaDetallesR.save(detConsolidado);

         // âœ… impuesto Ãºnico tomando base imponible = suma
         generarFecFacturaDetallesImpuestosConsolidado(idDetalle, suma);
      }
   }

   @Transactional
   public void generarFecFacturaDetalles(Long idfactura) {
      DefinirProjection definir = definirR.findDefinirWithoutFirma(1L);
      String codigoPorcentajeIva = resolverCodigoPorcentajeIva(definir);

      Facturas factura = facturasR.findById(idfactura)
            .orElseThrow(() -> new IllegalArgumentException("No existe la factura " + idfactura));

      BigDecimal interesCobrado = factura.getInterescobrado() == null
            ? BigDecimal.ZERO
            : factura.getInterescobrado();
      boolean hayInteres = interesCobrado.compareTo(BigDecimal.ZERO) > 0;

      List<Rubroxfac> rxf = rubroxfacR.findByIdfactura(idfactura);

      long rubroConservacion = 1004L;
      Set<Long> rubrosConsolidar = Set.of(rubroConservacion, 1006L, 1007L);

      List<Rubroxfac> aConsolidar = rxf.stream()
            .filter(x -> x.getIdrubro_rubros() != null
                  && x.getIdrubro_rubros().getIdrubro() != null
                  && rubrosConsolidar.contains(x.getIdrubro_rubros().getIdrubro()))
            .toList();

      List<Rubroxfac> normales = rxf.stream()
            .filter(x -> x.getIdrubro_rubros() != null
                  && x.getIdrubro_rubros().getIdrubro() != null
                  && !Objects.equals(x.getIdrubro_rubros().getIdrubro(), RUBRO_INTERES_ID)
                  && !rubrosConsolidar.contains(x.getIdrubro_rubros().getIdrubro()))
            .toList();

      List<Rubroxfac> rubrosInteres = rxf.stream()
            .filter(x -> x.getIdrubro_rubros() != null
                  && x.getIdrubro_rubros().getIdrubro() != null
                  && Objects.equals(x.getIdrubro_rubros().getIdrubro(), RUBRO_INTERES_ID))
            .toList();

      // ---------------------------
      // A) Construir y guardar DETALLES
      // ---------------------------
      Map<Long, Fec_factura_detalles> detallesPorId = new LinkedHashMap<>();

      // Rubros distintos de conservación e interés.
      for (Rubroxfac item : normales) {
         Long rubro = item.getIdrubro_rubros().getIdrubro();
         Long idDetalle = buildDetalleId(idfactura, rubro);
         BigDecimal baseImponible = calcularBaseImponible(item);

         Fec_factura_detalles d = new Fec_factura_detalles();
         d.setIdfactura(idfactura);
         d.setIdfacturadetalle(idDetalle);
         d.setCodigoprincipal(String.valueOf(rubro));
         d.setCantidad(BigDecimal.valueOf(item.getCantidad()));
         d.setPreciounitario(item.getValorunitario());
         d.setDescripcion(item.getIdrubro_rubros().getDescripcion());
         d.setDescuento(BigDecimal.ZERO);

         detallesPorId.put(idDetalle, d);
      }

      // Las líneas de conservación comparten el código 1004 en el detalle electrónico.
      BigDecimal suma = aConsolidar.stream()
            .map(this::calcularBaseImponible)
            .reduce(BigDecimal.ZERO, BigDecimal::add);

      boolean hayConsolidado = !aConsolidar.isEmpty();

      Long idDetalleConsolidado = null;
      if (hayConsolidado) {
         idDetalleConsolidado = buildDetalleId(idfactura, rubroConservacion);

         Fec_factura_detalles d = new Fec_factura_detalles();
         d.setIdfactura(idfactura);
         d.setIdfacturadetalle(idDetalleConsolidado);
         d.setCodigoprincipal(String.valueOf(rubroConservacion));
         d.setCantidad(BigDecimal.ONE);
         d.setPreciounitario(suma);
         d.setDescripcion("ConservaciÃ³n de fuentes");
         d.setDescuento(BigDecimal.ZERO);

         detallesPorId.put(idDetalleConsolidado, d);
      }

      Long idDetalleInteres = null;
      if (hayInteres) {
         idDetalleInteres = buildDetalleId(idfactura, RUBRO_INTERES_ID);

         Fec_factura_detalles detalleInteres = new Fec_factura_detalles();
         detalleInteres.setIdfactura(idfactura);
         detalleInteres.setIdfacturadetalle(idDetalleInteres);
         detalleInteres.setCodigoprincipal(String.valueOf(RUBRO_INTERES_ID));
         detalleInteres.setCantidad(BigDecimal.ONE);
         detalleInteres.setPreciounitario(interesCobrado);
         detalleInteres.setDescripcion(rubrosInteres.stream()
               .map(Rubroxfac::getIdrubro_rubros)
               .filter(Objects::nonNull)
               .map(rubro -> rubro.getDescripcion())
               .filter(Objects::nonNull)
               .findFirst()
               .orElse("Interés"));
         detalleInteres.setDescuento(BigDecimal.ZERO);

         detallesPorId.put(idDetalleInteres, detalleInteres);
      }

      // âœ… Guardar todos los DETALLES primero
      List<Fec_factura_detalles> detallesAGuardar = new ArrayList<>(detallesPorId.values());
      fecFacturaDetallesR.saveAll(detallesAGuardar);

      // âœ… Forzar que existan en BD antes de insertar impuestos
      fecFacturaDetallesR.flush();

      Set<Long> detalleIdsPersistidos = fecFacturaDetallesR.findByIdfactura(idfactura).stream()
            .map(Fec_factura_detalles::getIdfacturadetalle)
            .filter(Objects::nonNull)
            .collect(Collectors.toSet());

      // ---------------------------
      // B) Ahora sÃ­, construir y guardar IMPUESTOS
      // ---------------------------
      List<Fec_factura_detalles_impuestos> impuestos = new ArrayList<>();

      // impuestos de normales
      for (Rubroxfac item : normales) {
         Long rubro = item.getIdrubro_rubros().getIdrubro();
         Long idDetalle = buildDetalleId(idfactura, rubro);

         if (detalleIdsPersistidos.contains(idDetalle)) {
            impuestos.add(crearImpuesto(idDetalle, rubro, calcularBaseImponible(item),
                  rubroGeneraIva(item), codigoPorcentajeIva));
         }
      }

      // impuesto Ãºnico consolidado (1004)
      if (hayConsolidado && detalleIdsPersistidos.contains(idDetalleConsolidado)) {
         boolean consolidadoGravaIva = aConsolidar.stream()
               .anyMatch(this::rubroGeneraIva);
         impuestos.add(crearImpuesto(idDetalleConsolidado, rubroConservacion, suma, consolidadoGravaIva,
               codigoPorcentajeIva));
      }

      if (hayInteres && idDetalleInteres != null && detalleIdsPersistidos.contains(idDetalleInteres)) {
         boolean interesGravaIva = rubrosInteres.stream()
               .anyMatch(this::rubroGeneraIva);
         impuestos.add(crearImpuesto(idDetalleInteres, RUBRO_INTERES_ID, interesCobrado, interesGravaIva,
               codigoPorcentajeIva));
      }

      fecFacturaDetallesImpuestosR.saveAll(impuestos);
      fecFacturaDetallesImpuestosR.flush();
   }

   private Fec_factura_detalles_impuestos crearImpuesto(Long idDetalle, Long rubro, BigDecimal base,
         boolean aplicaIva, String codigoPorcentajeIva) {
      Fec_factura_detalles_impuestos imp = new Fec_factura_detalles_impuestos();

      // id Ãºnico (mejor hacerlo robusto, pero te dejo tu estilo)
      Long idImp = buildImpuestoId(idDetalle, rubro);

      imp.setIdfacturadetalleimpuestos(idImp);
      imp.setIdfacturadetalle(idDetalle);
      imp.setCodigoimpuesto(CODIGO_IMPUESTO_IVA);
      imp.setCodigoporcentaje(aplicaIva ? codigoPorcentajeIva : CODIGO_PORCENTAJE_IVA_0);
      imp.setBaseimponible(base);

      return imp;
   }

   private Long buildDetalleId(Long idfactura, Long rubro) {
      if (idfactura == null || rubro == null) {
         throw new IllegalArgumentException("idfactura y rubro son obligatorios para generar idfacturadetalle");
      }
      if (rubro >= DETALLE_RUBRO_FACTOR) {
         throw new IllegalArgumentException("idrubro fuera de rango para generar idfacturadetalle: " + rubro);
      }
      return idfactura * DETALLE_RUBRO_FACTOR + rubro;
   }

   private Long buildImpuestoId(Long idDetalle, Long rubro) {
      if (idDetalle == null || rubro == null) {
         throw new IllegalArgumentException("idDetalle y rubro son obligatorios para generar idfacturadetalleimpuestos");
      }
      if (rubro >= DETALLE_RUBRO_FACTOR) {
         throw new IllegalArgumentException("idrubro fuera de rango para generar idfacturadetalleimpuestos: " + rubro);
      }
      return rubro * IMPUESTO_RUBRO_FACTOR + idDetalle;
   }

   private String resolverCodigoPorcentajeIva(DefinirProjection definir) {
      BigDecimal porcentaje = normalizarPorcentajeIva(definir == null ? null : definir.getPorciva());
      if (BigDecimal.valueOf(12).compareTo(porcentaje) == 0) {
         return CODIGO_PORCENTAJE_IVA_12;
      }
      if (BigDecimal.valueOf(14).compareTo(porcentaje) == 0) {
         return CODIGO_PORCENTAJE_IVA_14;
      }
      if (BigDecimal.valueOf(15).compareTo(porcentaje) == 0) {
         return CODIGO_PORCENTAJE_IVA_15;
      }
      return CODIGO_PORCENTAJE_IVA_0;
   }

   private BigDecimal normalizarPorcentajeIva(BigDecimal porcentaje) {
      if (porcentaje == null) {
         return BigDecimal.ZERO;
      }

      BigDecimal normalizado = porcentaje.stripTrailingZeros();
      if (normalizado.compareTo(BigDecimal.ZERO) > 0 && normalizado.compareTo(BigDecimal.ONE) <= 0) {
         normalizado = normalizado.multiply(BigDecimal.valueOf(100));
      }

      return normalizado.stripTrailingZeros();
   }

   private BigDecimal calcularBaseImponible(Rubroxfac rubroxfac) {
      if (rubroxfac == null || rubroxfac.getValorunitario() == null) {
         return BigDecimal.ZERO;
      }

      BigDecimal cantidad = rubroxfac.getCantidad() == null
            ? BigDecimal.ONE
            : BigDecimal.valueOf(rubroxfac.getCantidad());

      return rubroxfac.getValorunitario().multiply(cantidad);
   }

   public Map<String, Object> construirValidacionSri(Long idfactura) {
      Map<String, Object> response = new LinkedHashMap<>();
      List<Fec_factura_detalles> detalles = fecFacturaDetallesR.findByIdfactura(idfactura);
      List<Long> idsDetalle = detalles.stream()
            .map(Fec_factura_detalles::getIdfacturadetalle)
            .filter(Objects::nonNull)
            .toList();

      List<Fec_factura_detalles_impuestos> impuestos = idsDetalle.isEmpty()
            ? List.of()
            : fecFacturaDetallesImpuestosR.findByIdfacturadetalleIn(idsDetalle);

      DefinirProjection definir = definirR.findDefinirWithoutFirma(1L);
      BigDecimal porcentajeIva = normalizarPorcentajeIva(definir == null ? null : definir.getPorciva());

      List<Map<String, Object>> detalleValidacion = new ArrayList<>();
      Map<String, Map<String, Object>> resumen = new LinkedHashMap<>();

      for (Fec_factura_detalles_impuestos imp : impuestos) {
         String codigo = imp.getCodigoimpuesto();
         String codigoPorcentaje = imp.getCodigoporcentaje();
         BigDecimal tarifa = obtenerTarifaDesdeCodigo(codigo, codigoPorcentaje, porcentajeIva);
         BigDecimal base = imp.getBaseimponible() == null ? BigDecimal.ZERO : imp.getBaseimponible();
         BigDecimal valor = calcularValorPorTarifa(base, tarifa);

         Map<String, Object> item = new LinkedHashMap<>();
         item.put("idfacturadetalle", imp.getIdfacturadetalle());
         item.put("codigo", codigo);
         item.put("codigoPorcentaje", codigoPorcentaje);
         item.put("tarifa", tarifa);
         item.put("baseImponible", base);
         item.put("valor", valor);
         item.put("etiqueta", etiquetaCodigoPorcentaje(codigoPorcentaje));
         detalleValidacion.add(item);

         String key = codigo + "|" + codigoPorcentaje;
         Map<String, Object> acumulado = resumen.computeIfAbsent(key, x -> {
            Map<String, Object> nuevo = new LinkedHashMap<>();
            nuevo.put("codigo", codigo);
            nuevo.put("codigoPorcentaje", codigoPorcentaje);
            nuevo.put("tarifa", tarifa);
            nuevo.put("baseImponible", BigDecimal.ZERO);
            nuevo.put("valor", BigDecimal.ZERO);
            nuevo.put("etiqueta", etiquetaCodigoPorcentaje(codigoPorcentaje));
            return nuevo;
         });

         acumulado.put("baseImponible", ((BigDecimal) acumulado.get("baseImponible")).add(base));
         acumulado.put("valor", ((BigDecimal) acumulado.get("valor")).add(valor));
      }

      BigDecimal subtotal = detalles.stream().map(d -> {
         if (d.getCantidad() == null || d.getPreciounitario() == null) {
            throw new IllegalArgumentException("Detalle electronico incompleto: " + d.getIdfacturadetalle());
         }
         return d.getCantidad().multiply(d.getPreciounitario())
               .subtract(d.getDescuento() == null ? BigDecimal.ZERO : d.getDescuento())
               .setScale(2, java.math.RoundingMode.HALF_UP);
      }).reduce(BigDecimal.ZERO, BigDecimal::add);
      BigDecimal totalImpuestos = detalleValidacion.stream()
            .map(item -> (BigDecimal) item.get("valor"))
            .reduce(BigDecimal.ZERO, BigDecimal::add);
      BigDecimal importeTotal = subtotal.add(totalImpuestos).setScale(2, java.math.RoundingMode.HALF_UP);
      BigDecimal totalPagos = fecFacturaPagosR.getByIdfactura(idfactura).stream()
            .map(Fec_factura_pagos::getTotal).filter(Objects::nonNull)
            .reduce(BigDecimal.ZERO, BigDecimal::add).setScale(2, java.math.RoundingMode.HALF_UP);
      response.put("subtotal", subtotal);
      response.put("totalImpuestos", totalImpuestos);
      response.put("importeTotal", importeTotal);
      response.put("totalPagos", totalPagos);
      response.put("diferenciaPagos", importeTotal.subtract(totalPagos));
      response.put("pagosCoinciden", importeTotal.compareTo(totalPagos) == 0);
      response.put("detalle", detalleValidacion);
      response.put("resumen", new ArrayList<>(resumen.values()));
      return response;
   }

   private BigDecimal obtenerTarifaDesdeCodigo(String codigoImpuesto, String codigoPorcentaje, BigDecimal porcentajeIva) {
      if (!CODIGO_IMPUESTO_IVA.equals(codigoImpuesto) || codigoPorcentaje == null || CODIGO_PORCENTAJE_IVA_0.equals(codigoPorcentaje)) {
         return BigDecimal.ZERO.setScale(2, java.math.RoundingMode.UP);
      }

      return switch (codigoPorcentaje) {
         case "2" -> BigDecimal.valueOf(12);
         case "3" -> BigDecimal.valueOf(14);
         case "4" -> BigDecimal.valueOf(15);
         case "5" -> BigDecimal.valueOf(5);
         default -> BigDecimal.ZERO;
      };
   }

   private BigDecimal calcularValorPorTarifa(BigDecimal baseImponible, BigDecimal tarifa) {
      if (baseImponible == null || tarifa == null || tarifa.compareTo(BigDecimal.ZERO) <= 0) {
         return BigDecimal.ZERO.setScale(2, java.math.RoundingMode.UP);
      }
      return baseImponible.multiply(tarifa).divide(BigDecimal.valueOf(100), 2, java.math.RoundingMode.HALF_UP);
   }

   private String etiquetaCodigoPorcentaje(String codigoPorcentaje) {
      return switch (codigoPorcentaje == null ? "" : codigoPorcentaje.trim()) {
         case "0" -> "IVA 0%";
         case "2" -> "IVA 12%";
         case "3" -> "IVA 14%";
         case "4" -> "IVA 15%";
         case "5" -> "IVA 5%";
         default -> "CODIGO " + (codigoPorcentaje == null ? "-" : codigoPorcentaje);
      };
   }

   private boolean rubroGeneraIva(Rubroxfac rubroxfac) {
      return rubroxfac != null
            && rubroxfac.getIdrubro_rubros() != null
            && Boolean.TRUE.equals(rubroxfac.getIdrubro_rubros().getSwiva());
   }

   public void generarFecFacturaDetallesImpuestos(Rubroxfac rxf, Long idfecfacturadetalle) {
      Fec_factura_detalles_impuestos fecFacturaDetallesImpuestos = new Fec_factura_detalles_impuestos();

      String idfacdetalleimpuestos = String.valueOf(
            rxf.getIdrubro_rubros().getIdrubro() + "" + idfecfacturadetalle);

      fecFacturaDetallesImpuestos.setIdfacturadetalleimpuestos(Long.valueOf(idfacdetalleimpuestos));
      fecFacturaDetallesImpuestos.setIdfacturadetalle(idfecfacturadetalle);
      fecFacturaDetallesImpuestos.setCodigoimpuesto("2");
      fecFacturaDetallesImpuestos.setCodigoporcentaje("0");
      fecFacturaDetallesImpuestos.setBaseimponible(rxf.getValorunitario());

      fecFacturaDetallesImpuestosR.save(fecFacturaDetallesImpuestos);
   }

   // âœ… impuesto Ãºnico para el consolidado 1004
   public void generarFecFacturaDetallesImpuestosConsolidado(Long idfecfacturadetalle, BigDecimal baseImponible) {

      Fec_factura_detalles_impuestos imp = new Fec_factura_detalles_impuestos();

      // id Ãºnico (puedes dejar esta lÃ³gica o definir una mÃ¡s segura)
      String idfacdetalleimpuestos = String.valueOf(1004L + "" + idfecfacturadetalle);

      imp.setIdfacturadetalleimpuestos(Long.valueOf(idfacdetalleimpuestos));
      imp.setIdfacturadetalle(idfecfacturadetalle);
      imp.setCodigoimpuesto("2");
      imp.setCodigoporcentaje("0");
      imp.setBaseimponible(baseImponible); // âœ… suma

      fecFacturaDetallesImpuestosR.save(imp);
   }

   @Transactional
   public Map<String, Object> sincronizarPagoPendiente(Long idfactura) {
      Fec_factura factura = dao.findById(idfactura)
            .orElseThrow(() -> new IllegalArgumentException("No existe la factura electronica"));
      entityManager.refresh(factura, javax.persistence.LockModeType.PESSIMISTIC_WRITE);
      if (!"I".equals(factura.getEstado()) || factura.getFechaAutorizacion() != null
            || (factura.getXmlautorizado() != null && !factura.getXmlautorizado().isBlank())
            || (factura.getIntentosAutorizacion() != null && factura.getIntentosAutorizacion() > 0)) {
         throw new IllegalArgumentException("Solo se puede sincronizar una factura inicial sin intentos de autorizacion ni XML autorizado");
      }
      List<Fec_factura_pagos> pagos = fecFacturaPagosR.getByIdfactura(idfactura);
      if (pagos.size() != 1) {
         throw new IllegalArgumentException("La factura debe tener un solo pago; revise manualmente los pagos multiples o ausentes");
      }
      Map<String, Object> resumen = construirValidacionSri(idfactura);
      BigDecimal total = (BigDecimal) resumen.get("importeTotal");
      if (total.signum() <= 0) throw new IllegalArgumentException("El total de la factura debe ser positivo");
      Fec_factura_pagos pago = pagos.get(0);
      BigDecimal anterior = pago.getTotal();
      pago.setTotal(total);
      fecFacturaPagosR.save(pago);
      resumen.put("pagoAnterior", anterior);
      resumen.put("totalPagos", total);
      resumen.put("diferenciaPagos", BigDecimal.ZERO.setScale(2));
      resumen.put("pagosCoinciden", true);
      return resumen;
   }

   public void generarFecFacturaPagos(Long idfactura, Long m3) {
      Facturas factura = facturasR.findById(idfactura)
            .orElseThrow(() -> new IllegalArgumentException("No existe la factura " + idfactura));
      BigDecimal total = (BigDecimal) construirValidacionSri(idfactura).get("importeTotal");
      if (total == null || total.signum() <= 0) {
         throw new IllegalArgumentException("La factura electronica no tiene detalles con importe positivo");
      }
      Fec_factura_pagos pago = new Fec_factura_pagos();
      pago.setTotal(total);
      Long forma = factura.getFormapago();
      if (forma != null && Set.of(1L, 3L, 6L).contains(forma)) {
         pago.setFormapago("01");
      } else if (forma != null && Set.of(4L, 7L).contains(forma)) {
         pago.setFormapago("20");
      } else if (Long.valueOf(5L).equals(forma)) {
         pago.setFormapago("19");
      } else {
         throw new IllegalArgumentException("Forma de pago no configurada para la factura " + idfactura);
      }
      pago.setIdfacturapagos(Long.valueOf(idfactura + "" + m3));
      pago.setUnidadtiempo("dias");
      pago.setPlazo(0);
      pago.setIdfactura(idfactura);
      fecFacturaPagosR.save(pago);
   }

   // COMPLEMENTOS PARA GENERAR LA FECFACTURA
   public static String[] separarCodigo(String codigo) {
      if (codigo == null || !codigo.contains("-")) {
         throw new IllegalArgumentException("El cÃ³digo no tiene el formato esperado");
      }

      // Separa por guiones
      String[] partes = codigo.split("-");

      if (partes.length != 3) {
         throw new IllegalArgumentException("El cÃ³digo debe tener 3 partes (ej: 001-013-000022233)");
      }

      return partes;
   }
   // 2909202501046002881000110020180003172614598738814

   public String generarClaveAcceso(Fec_factura factura, DefinirProjection definir) {
      Objects.requireNonNull(factura, "Factura no puede ser nula");
      Objects.requireNonNull(definir, "Definir no puede ser nulo");

      // 1) Fecha de emisiÃ³n (DDMMYYYY)
      String fechaEmision = formatToDDMMYYYY(factura.getFechaemision());

      // 2) Tipo de comprobante (2 dÃ­gitos)
      String tipoComprobante = TIPO_COMPROBANTE_FACTURA;

      // 3) RUC del emisor (13 dÃ­gitos)
      String ruc = leftPadDigits(requireDigits(definir.getRuc(), "RUC"), 13);

      // 4) Ambiente (1 dÃ­gito: 1=Pruebas, 2=ProducciÃ³n)
      String ambiente = requireDigits(definir.getTipoambiente() == null ? null : definir.getTipoambiente().toString(),
            "Tipo de ambiente");
      if (!(ambiente.equals("1") || ambiente.equals("2"))) {
         throw new IllegalArgumentException("El ambiente debe ser '1' (pruebas) o '2' (producciÃ³n)");
      }

      // 5) Serie: 3 dÃ­gitos establecimiento + 3 dÃ­gitos punto de emisiÃ³n
      String estab = leftPadDigits(requireDigits(factura.getEstablecimiento(), "Establecimiento"), 3);
      String ptoEmi = leftPadDigits(requireDigits(factura.getPuntoemision(), "Punto de emisiÃ³n"), 3);
      String serie = estab + ptoEmi;

      // 6) Secuencial (9 dÃ­gitos)
      String secuencial = leftPadDigits(requireDigits(factura.getSecuencial(), "Secuencial"), 9);

      // 7) CÃ³digo numÃ©rico (8 dÃ­gitos) â€” aleatorio o el que definas en tu negocio
      String codigoNumerico = generarCodigoNumerico8();

      // 8) Tipo de emisiÃ³n (1 dÃ­gito, normal=1)
      String tipoEmision = "1";

      // Concatenar base de 48 dÃ­gitos
      String base48 = fechaEmision + tipoComprobante + ruc + ambiente + serie + secuencial + codigoNumerico
            + tipoEmision;

      if (base48.length() != 48) {
         throw new IllegalStateException(
               "La base de la clave de acceso debe tener 48 dÃ­gitos, actual: " + base48.length());
      }
      if (!base48.chars().allMatch(Character::isDigit)) {
         throw new IllegalStateException("La base de la clave de acceso debe contener solo dÃ­gitos");
      }

      // 9) DÃ­gito verificador (mÃ³dulo 11 con pesos 2..7 de derecha a izquierda)
      char dv = calcularDigitoVerificadorModulo11(base48);

      // 10) Clave completa (49 dÃ­gitos)
      return base48 + dv;
   }

   // ----------------- Utilidades -----------------

   /** Formatea LocalDateTime a DDMMYYYY (SRI). */
   private String formatToDDMMYYYY(LocalDateTime dateTime) {
      if (dateTime == null)
         throw new IllegalArgumentException("La fecha no puede ser nula");
      return dateTime.format(DDMMYYYY);
   }

   /** Genera un cÃ³digo numÃ©rico aleatorio de 8 dÃ­gitos (00000000â€“99999999). */
   private static String generarCodigoNumerico8() {
      // Si no deseas ceros a la izquierda, usa rango 10000000..99999999
      int n = ThreadLocalRandom.current().nextInt(0, 100_000_000);
      return String.format("%08d", n);
   }

   /**
    * CÃ¡lculo del dÃ­gito verificador para clave de acceso SRI (mÃ³dulo 11):
    * - PonderaciÃ³n cÃ­clica 2..7 de derecha a izquierda.
    * - dv = 11 - (suma % 11)
    * - Si dv == 11 -> 0 ; si dv == 10 -> 1.
    */
   private static char calcularDigitoVerificadorModulo11(String base48) {
      if (base48 == null || base48.length() != 48 || !base48.chars().allMatch(Character::isDigit)) {
         throw new IllegalArgumentException("Se espera base de 48 dÃ­gitos numÃ©ricos");
      }
      final int[] pesos = { 2, 3, 4, 5, 6, 7 };
      int suma = 0;
      int idx = 0;
      for (int i = base48.length() - 1; i >= 0; i--) {
         int digito = base48.charAt(i) - '0';
         suma += digito * pesos[idx];
         idx = (idx + 1) % pesos.length;
      }
      int mod = suma % 11;
      int dv = 11 - mod;
      if (dv == 11)
         dv = 0;
      else if (dv == 10)
         dv = 1;
      return (char) ('0' + dv);
   }

   /** Verifica y normaliza que el texto contenga solo dÃ­gitos. */
   private static String requireDigits(String value, String label) {
      if (value == null || value.isBlank())
         throw new IllegalArgumentException(label + " no puede ser nulo o vacÃ­o");
      String digits = value.replaceAll("\\D", "");
      if (digits.isEmpty())
         throw new IllegalArgumentException(label + " debe contener dÃ­gitos");
      return digits;
   }

   /** Rellena a la izquierda con ceros hasta la longitud indicada. */
   private static String leftPadDigits(String digits, int length) {
      if (!digits.chars().allMatch(Character::isDigit))
         throw new IllegalArgumentException("Valor no numÃ©rico: " + digits);
      if (digits.length() > length)
         throw new IllegalArgumentException("Longitud mayor a " + length + ": " + digits);
      return String.format("%0" + length + "d", Long.parseLong(digits));
   }

   public static void validarClaveAcceso(String clave) {
      if (clave == null || !clave.matches("\\d{49}")) {
         throw new IllegalArgumentException("claveAcceso invÃ¡lida: debe tener 49 dÃ­gitos");
      }
   }

   public void delete(Long id) {
      dao.deleteById(id);
   }

   private String clean(String value) {
      if (value == null) {
         return null;
      }
      String trimmed = value.trim();
      return trimmed.isEmpty() ? null : trimmed;
   }

   private String digits(String value) {
      String cleaned = clean(value);
      if (cleaned == null) {
         return null;
      }
      String onlyDigits = cleaned.replaceAll("\\D", "");
      return onlyDigits.isEmpty() ? null : onlyDigits;
   }

}


