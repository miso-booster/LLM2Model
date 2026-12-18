package es.uam.llm2model.experiment;

import java.util.ArrayList;
import java.util.List;

public class ExperimentTracker {

    private final List<RunRecord> runs = new ArrayList<>();

    public void add(RunRecord record) {
        runs.add(record);
    }

    public List<RunRecord> getRuns() {
        return runs;
    }

    // METRICS
    public double syntaxSuccessRate() {
        return runs.stream().filter(RunRecord::isFormatValid).count() / (double) runs.size();
    }

    public double taskSuccessRate() {
        return runs.stream().filter(RunRecord::isMeetsSpecification).count() / (double) runs.size();
    }

    public double avgAttempts() {
        return runs.stream().mapToInt(RunRecord::getAttempts).average().orElse(0);
    }

    public double avgTime() {
        return runs.stream().mapToLong(r -> r.getDurationMs()).average().orElse(0);
    }
    
    public void printRunRecords() {
        runs.forEach(System.out::println);
    }
    
    public void printDetailedRunRecords() {
        runs.forEach(r -> System.out.println(r.toDetailedString()));
    }
    
    public void printSummary() {
        System.out.println("===== EXPERIMENT SUMMARY =====");
        System.out.println("Runs: " + runs.size());
        System.out.println("Format valid rate: " + syntaxSuccessRate());
        System.out.println("Task Success rate: " + taskSuccessRate());
        System.out.println("Avg attempts: " + avgAttempts());
        System.out.println("Avg time (ms): " + avgTime());
    }
}