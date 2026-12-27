package com.relay.attribution;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.relay.attribution.AttributionSimulator.SimulationResponse;

import jakarta.validation.Valid;

@RestController
public class SimulationController {

    private final AttributionSimulator simulator;

    public SimulationController(AttributionSimulator simulator) {
        this.simulator = simulator;
    }

    @PostMapping("/api/v1/simulations/attribution")
    public SimulationResponse simulate(@Valid @RequestBody SimulationRequest request) {
        return simulator.simulate(request);
    }
}
