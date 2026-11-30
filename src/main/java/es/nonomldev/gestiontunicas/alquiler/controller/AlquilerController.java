package es.nonomldev.gestiontunicas.alquiler.controller;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import es.nonomldev.gestiontunicas.alquiler.dto.AlquilerDTO;
import es.nonomldev.gestiontunicas.alquiler.dto.CambioTunicaRequest;
import es.nonomldev.gestiontunicas.alquiler.dto.EntregaRequest;
import es.nonomldev.gestiontunicas.alquiler.dto.SituacionHermanoDTO;
import es.nonomldev.gestiontunicas.alquiler.service.AlquilerService;
import es.nonomldev.gestiontunicas.alquiler.service.SituacionHermanoService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/**
 * Entrega y cambio de túnicas en el reparto abierto (solo puede haber uno). Entregan y cambian
 * Administrador, Prioste, Secretario y Capiller; el Mayordomo no (matriz del análisis §3). La
 * situación del hermano la ve cualquier usuario, como su ficha. Si una regla lo impide, la respuesta
 * es 409 con el motivo exacto en {@code detail}.
 */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class AlquilerController {

	static final String PUEDE_ENTREGAR = "hasAnyRole('ADMIN', 'PRIOSTE', 'SECRETARIO', 'CAPILLER')";

	private final AlquilerService alquilerService;
	private final SituacionHermanoService situacionService;

	/** Qué le toca al hermano en el reparto abierto (renovación, nueva alta o cambio) o por qué no puede alquilar. */
	@GetMapping("/hermanos/{hermanoId}/situacion")
	public SituacionHermanoDTO situacion(@PathVariable Long hermanoId) {
		return situacionService.evaluar(hermanoId);
	}

	/** Entrega una túnica y emite su resguardo. El tipo, la jornada y la limosna los decide el servidor. */
	@PostMapping("/alquileres")
	@ResponseStatus(HttpStatus.CREATED)
	@PreAuthorize(PUEDE_ENTREGAR)
	public AlquilerDTO entregar(@Valid @RequestBody EntregaRequest request) {
		return alquilerService.entregar(request);
	}

	/** Cambia la túnica de una entrega activa: revisión de las 5 piezas, nueva entrega y nuevo resguardo. */
	@PostMapping("/alquileres/{id}/cambio")
	@ResponseStatus(HttpStatus.CREATED)
	@PreAuthorize(PUEDE_ENTREGAR)
	public AlquilerDTO cambiar(@PathVariable Long id, @Valid @RequestBody CambioTunicaRequest request) {
		return alquilerService.cambiar(id, request);
	}

}
