package com.example.demo;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

/**
 * Gera tráfego periódico para que a stack tenha traces, métricas e logs
 * contínuos sem depender de chamadas manuais via curl.
 */
@Component
public class TrafficGenerator {

    private static final Logger log = LoggerFactory.getLogger(TrafficGenerator.class);

    private final RestTemplate restTemplate;

    public TrafficGenerator(RestTemplate restTemplate) {
        this.restTemplate = restTemplate;
    }

    @Scheduled(fixedDelay = 5000, initialDelay = 15000)
    public void generateTraffic() {
        try {
            restTemplate.getForObject("http://localhost:8080/api/hello", String.class);
        } catch (Exception e) {
            log.error("Falha ao gerar tráfego de teste", e);
        }
    }

    /**
     * Chama o endpoint propositalmente quebrado para manter um fluxo constante
     * de traces/logs de erro na stack, sem precisar de curl manual.
     */
    @Scheduled(fixedDelay = 20000, initialDelay = 20000)
    public void generateBrokenTraffic() {
        try {
            restTemplate.getForObject("http://localhost:8080/api/broken", String.class);
        } catch (Exception e) {
            log.debug("Chamada de teste ao /api/broken retornou erro (esperado): {}", e.getMessage());
        }
    }
}
