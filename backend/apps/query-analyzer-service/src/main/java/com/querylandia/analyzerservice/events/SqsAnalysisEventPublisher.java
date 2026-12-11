package com.querylandia.analyzerservice.events;

import com.querylandia.contracts.ExplainResponseDto;
import java.net.URI;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.http.SdkHttpConfigurationOption;
import software.amazon.awssdk.http.apache.ApacheHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.CreateQueueRequest;
import software.amazon.awssdk.services.sqs.model.SendMessageRequest;
import software.amazon.awssdk.utils.AttributeMap;
import tools.jackson.databind.ObjectMapper;

/**
 * Publishes asynchronous SQL analysis telemetry events to SQS (Official AWS Emulator / AWS) when enabled.
 */
@Component
@ConditionalOnProperty(prefix = "querylandia.aws.sqs", name = "enabled", havingValue = "true")
public class SqsAnalysisEventPublisher implements AnalysisEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(SqsAnalysisEventPublisher.class);

    private final SqsClient sqsClient;
    private final String queueName;
    private final String endpoint;
    private final ObjectMapper objectMapper;
    private final AtomicReference<String> resolvedQueueUrl = new AtomicReference<>();

    public SqsAnalysisEventPublisher(String endpoint, String region, String queueName, ObjectMapper objectMapper) {
        this(endpoint, region, queueName, false, objectMapper);
    }

    @Autowired
    public SqsAnalysisEventPublisher(
            @Value("${querylandia.aws.sqs.endpoint:https://localhost:9297}") String endpoint,
            @Value("${querylandia.aws.sqs.region:us-east-1}") String region,
            @Value("${querylandia.aws.sqs.queue-name:querylandia-analysis-events}") String queueName,
            @Value("${querylandia.aws.sqs.insecure-tls:false}") boolean insecureTls,
            ObjectMapper objectMapper) {
        var builder = SqsClient.builder()
                .endpointOverride(URI.create(endpoint))
                .region(Region.of(region))
                .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create("test", "test")));
        if (insecureTls) {
            // Only enabled for local aws-emulator self-signed TLS certificates
            builder.httpClient(ApacheHttpClient.builder()
                    .buildWithDefaults(AttributeMap.builder()
                            .put(SdkHttpConfigurationOption.TRUST_ALL_CERTIFICATES, Boolean.TRUE)
                            .build()));
        }
        this.sqsClient = builder.build();
        this.queueName = queueName;
        this.endpoint = endpoint;
        this.objectMapper = objectMapper;
    }

    @Override
    public void publishExplainCompleted(ExplainResponseDto response) {
        try {
            String queueUrl = ensureQueueUrl();
            String body = objectMapper.writeValueAsString(Map.of(
                    "eventType", "ExplainCompleted",
                    "timestamp", Instant.now().toString(),
                    "rootNodeType", response.summary().rootNodeType(),
                    "totalSharedBlocks", response.summary().totalSharedBlocks(),
                    "findingsCount", response.diagnostics().size()));
            sqsClient.sendMessage(SendMessageRequest.builder()
                    .queueUrl(queueUrl)
                    .messageBody(body)
                    .build());
        } catch (Exception ex) {
            // Event publishing is best-effort and must never fail the synchronous Fast Path
            log.warn("SQS telemetry publish skipped ({}): {}", endpoint, ex.getMessage());
        }
    }

    private String ensureQueueUrl() {
        String existing = resolvedQueueUrl.get();
        if (existing != null) {
            return existing;
        }
        String url = sqsClient
                .createQueue(CreateQueueRequest.builder().queueName(queueName).build())
                .queueUrl();
        resolvedQueueUrl.compareAndSet(null, url);
        return resolvedQueueUrl.get();
    }
}
