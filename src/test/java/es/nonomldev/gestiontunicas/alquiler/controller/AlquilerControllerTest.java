package es.nonomldev.gestiontunicas.alquiler.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import es.nonomldev.gestiontunicas.alquiler.dto.CambioTunicaRequest;
import es.nonomldev.gestiontunicas.alquiler.dto.EntregaRequest;
import es.nonomldev.gestiontunicas.alquiler.dto.SituacionHermanoDTO;
import es.nonomldev.gestiontunicas.alquiler.service.AlquilerService;
import es.nonomldev.gestiontunicas.alquiler.service.SituacionHermanoService;
import es.nonomldev.gestiontunicas.comun.config.WebConfig;
import es.nonomldev.gestiontunicas.comun.exception.ManejadorErrores;
import es.nonomldev.gestiontunicas.comun.exception.RecursoNoEncontradoException;
import es.nonomldev.gestiontunicas.comun.exception.ReglaNegocioException;
import es.nonomldev.gestiontunicas.seguridad.config.SecurityConfig;

/** ENT-01: una regla de negocio que impide entregar o cambiar llega como 409 con el motivo exacto. */
@WebMvcTest(AlquilerController.class)
@Import({ SecurityConfig.class, WebConfig.class, ManejadorErrores.class })
@TestPropertySource(properties = {
		"app.seguridad.jwt.secret=clave-de-pruebas-de-al-menos-32-caracteres",
		"app.seguridad.jwt.duracion=PT15M",
		"app.seguridad.jwt.duracion-refresh=PT12H" })
class AlquilerControllerTest {

	private static final String ENTREGA = """
			{"hermanoId":5,"tunicaId":42,"alturaHermanoCm":150,"telefono":null,
			 "renovacionDeclarada":false,"enviarEmail":false,"observaciones":null}
			""";
	private static final String REVISION = "[" + String.join(",",
			"{\"tipoPieza\":\"TUNICA\",\"resultado\":\"CORRECTA\"}",
			"{\"tipoPieza\":\"CAPA\",\"resultado\":\"CORRECTA\"}",
			"{\"tipoPieza\":\"ANTIFAZ\",\"resultado\":\"CORRECTA\"}",
			"{\"tipoPieza\":\"CINGULO\",\"resultado\":\"CORRECTA\"}",
			"{\"tipoPieza\":\"TALEGA\",\"resultado\":\"CORRECTA\"}") + "]";
	private static final String CAMBIO = """
			{"tunicaNuevaId":43,"alturaHermanoCm":152,"revisionTunicaActual":%s,"observaciones":null}
			""".formatted(REVISION);

	@Autowired
	private MockMvc mvc;

	@MockitoBean
	private AlquilerService alquilerService;

	@MockitoBean
	private SituacionHermanoService situacionService;

	@Test
	void laSituacionDiceElMotivoPorElQueNoPuedeAlquilar() throws Exception {
		when(situacionService.evaluar(5L)).thenReturn(new SituacionHermanoDTO(5L, 1L, 2027, false, null,
				"Sanción pendiente de 15,00 €", null, null, null, null, null, null, false, true));

		mvc.perform(get("/api/v1/hermanos/5/situacion").with(rol("MAYORDOMO")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.puedeAlquilar").value(false))
				.andExpect(jsonPath("$.motivo").value("Sanción pendiente de 15,00 €"));
	}

	@Test
	void sinRepartoAbiertoLaSituacionDevuelve409() throws Exception {
		when(situacionService.evaluar(5L)).thenThrow(new ReglaNegocioException("No hay ningún reparto abierto"));

		mvc.perform(get("/api/v1/hermanos/5/situacion").with(rol("PRIOSTE")))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.detail").value("No hay ningún reparto abierto"));
	}

	@ParameterizedTest(name = "{0}")
	@ValueSource(strings = {
			"Vetado para el reparto 2027: No devolvió la túnica",
			"El hermano ya tiene la túnica 42: usa «Cambiar túnica»",
			"La túnica 42 está reservada para otro hermano",
			"La túnica 42 no está disponible: está en reparación",
			"La jornada 1 no permite nuevas altas",
			"Hoy no hay jornada de reparto",
			"Falta un teléfono de contacto: sale en el resguardo",
			"La renovación declarada solo existe en el modo transición 2027" })
	void unaEntregaNoPermitidaDevuelve409ConElMotivo(String motivo) throws Exception {
		when(alquilerService.entregar(any(EntregaRequest.class))).thenThrow(new ReglaNegocioException(motivo));

		mvc.perform(post("/api/v1/alquileres").contentType(MediaType.APPLICATION_JSON).content(ENTREGA)
				.with(rol("PRIOSTE")))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.title").value("Operación no permitida"))
				.andExpect(jsonPath("$.detail").value(motivo));
	}

	@Test
	void entregarUnaTunicaQueNoExisteDevuelve404() throws Exception {
		when(alquilerService.entregar(any(EntregaRequest.class)))
				.thenThrow(new RecursoNoEncontradoException("la túnica", 42L));

		mvc.perform(post("/api/v1/alquileres").contentType(MediaType.APPLICATION_JSON).content(ENTREGA)
				.with(rol("CAPILLER")))
				.andExpect(status().isNotFound());
	}

	@Test
	void unaEntregaSinAlturaSeRechazaSinLlegarAlServicio() throws Exception {
		String entrega = ENTREGA.replace("\"alturaHermanoCm\":150", "\"alturaHermanoCm\":null");

		mvc.perform(post("/api/v1/alquileres").contentType(MediaType.APPLICATION_JSON).content(entrega)
				.with(rol("PRIOSTE")))
				.andExpect(status().isBadRequest());
		verifyNoInteractions(alquilerService);
	}

	@Test
	void unCambioNoPermitidoDevuelve409ConElMotivo() throws Exception {
		String motivo = "Solo se puede cambiar una túnica entregada en el reparto en curso";
		when(alquilerService.cambiar(eq(7L), any(CambioTunicaRequest.class))).thenThrow(new ReglaNegocioException(motivo));

		mvc.perform(post("/api/v1/alquileres/7/cambio").contentType(MediaType.APPLICATION_JSON).content(CAMBIO)
				.with(rol("SECRETARIO")))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.detail").value(motivo));
	}

	@Test
	void unCambioSinRevisarLasCincoPiezasSeRechazaSinLlegarAlServicio() throws Exception {
		String cambio = CAMBIO.replace(",{\"tipoPieza\":\"TALEGA\",\"resultado\":\"CORRECTA\"}", "");

		mvc.perform(post("/api/v1/alquileres/7/cambio").contentType(MediaType.APPLICATION_JSON).content(cambio)
				.with(rol("PRIOSTE")))
				.andExpect(status().isBadRequest());
		verifyNoInteractions(alquilerService);
	}

	private static RequestPostProcessor rol(String rol) {
		return jwt().authorities(new SimpleGrantedAuthority("ROLE_" + rol));
	}

}
