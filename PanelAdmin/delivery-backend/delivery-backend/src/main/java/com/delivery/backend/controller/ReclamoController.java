package com.delivery.backend.controller;

import com.delivery.backend.dto.CambiarEstadoReclamoRequest;
import com.delivery.backend.dto.CrearReclamoRequest;
import com.delivery.backend.dto.ReclamoResponse;
import com.delivery.backend.service.ReclamoService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1")
public class ReclamoController {

    private final ReclamoService reclamoService;

    public ReclamoController(ReclamoService reclamoService) {
        this.reclamoService = reclamoService;
    }

    @GetMapping("/reclamos")
    public ResponseEntity<List<ReclamoResponse>> listar() {
        return ResponseEntity.ok(reclamoService.listar());
    }

    @GetMapping("/reclamos/{id}")
    public ResponseEntity<ReclamoResponse> obtenerPorId(@PathVariable Long id) {
        return ResponseEntity.ok(reclamoService.obtenerPorId(id));
    }

    @GetMapping("/pedidos/{pedidoId}/reclamos")
    public ResponseEntity<List<ReclamoResponse>> listarPorPedido(
            @PathVariable Long pedidoId) {
        return ResponseEntity.ok(reclamoService.listarPorPedido(pedidoId));
    }

    @PostMapping("/reclamos")
    public ResponseEntity<ReclamoResponse> crear(
            @Valid @RequestBody CrearReclamoRequest request) {
        ReclamoResponse response = reclamoService.crear(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PatchMapping("/reclamos/{id}/estado")
    public ResponseEntity<ReclamoResponse> cambiarEstado(
            @PathVariable Long id,
            @Valid @RequestBody CambiarEstadoReclamoRequest request) {
        return ResponseEntity.ok(reclamoService.cambiarEstado(id, request));
    }
}
