package es.uam.llm2model;

import java.util.List;

import es.uam.llm.LLMProvider;
import es.uam.llm2model.pipeline.format.RepresentationFormat;

/**
 * Configuration object for experiment execution.
 */
public class ExperimentConfig {

	// =========================================================
	// EXPERIMENT INFO
	// =========================================================

	private final String metamodelName;
	private final LLMProvider llmProvider;

	// =========================================================
	// PATHS
	// =========================================================

	private final String basePath;
	private final String outputsFolder;
	private final String metamodelsFolder;

	// =========================================================
	// FILE EXTENSIONS
	// =========================================================

	private final String metamodelExtension;
	private final String modelExtension;

	// =========================================================
	// EXECUTION FLAGS
	// =========================================================

	private final boolean printPrompt;
	private final boolean printResponse;
	private final boolean saveResponse;
	private final boolean savePrompt;
	private final boolean saveModel;
	private final boolean saveMetamodel;
	private final boolean printModel;
	private final boolean printRunId;
	private final boolean debug;

	// =========================================================
	// EXPERIMENT EXECUTION
	// =========================================================

	private final int numRuns;

	// =========================================================
	// FORMATS
	// =========================================================

	private final RepresentationFormat metamodelFormat;
	private final RepresentationFormat modelFormat;

	// =========================================================
	// EXPERIMENT PARAMETERS
	// =========================================================

	private final List<Integer> instances;
	private final List<Integer> references;
	private final List<Double> temperatures;
	private final String llmModelName;
	private final Boolean reasoning;

	// =========================================================
	// CONSTRUCTOR
	// =========================================================

	private ExperimentConfig(Builder builder) {
		this.metamodelName = builder.metamodelName;
		this.llmProvider = builder.llmProvider;
		this.llmModelName = builder.llmModelName;
		this.reasoning = builder.reasoning;

		this.basePath = builder.basePath;
		this.outputsFolder = builder.outputsFolder;
		this.metamodelsFolder = builder.metamodelsFolder;

		this.metamodelExtension = builder.metamodelExtension;
		this.modelExtension = builder.modelExtension;

		this.printPrompt = builder.printPrompt;
		this.printResponse = builder.printResponse;
		this.saveResponse = builder.saveResponse;
		this.savePrompt = builder.savePrompt;
		this.saveMetamodel = builder.saveMetamodel;
		this.saveModel = builder.saveModel;
		this.printModel = builder.printModel;
		this.printRunId = builder.printRunId;
		this.debug = builder.debug;

		this.numRuns = builder.numRuns;

		this.metamodelFormat = builder.metamodelFormat;
		this.modelFormat = builder.modelFormat;

		this.instances = builder.instances;
		this.references = builder.references;
		this.temperatures = builder.temperatures;
	}

	// =========================================================
	// BUILDER
	// =========================================================

	public static class Builder {

		// =====================================================
		// REQUIRED
		// =====================================================

		private final String metamodelName;
		private final LLMProvider llmProvider;

		private final RepresentationFormat metamodelFormat;
		private final RepresentationFormat modelFormat;

		private final List<Integer> instances;
		private final List<Integer> references;
		private final List<Double> temperatures;

		// =====================================================
		// OPTIONAL DEFAULT VALUES
		// =====================================================

		private String basePath = "./";
		private String outputsFolder = "outputs/";
		private String metamodelsFolder = "metamodels/";

		private String metamodelExtension = ".ecore";
		private String modelExtension = ".xmi";

		private boolean printPrompt;
		private boolean printResponse;
		private boolean saveResponse;
		private boolean savePrompt;
		private boolean saveMetamodel;
		private boolean saveModel;
		private boolean printModel;
		private boolean printRunId;
		private boolean debug;

		private int numRuns;
		private String llmModelName;
		private Boolean reasoning;

		// =====================================================
		// CONSTRUCTOR
		// =====================================================

		public Builder(
				String metamodelName,
				LLMProvider llmProvider,
				RepresentationFormat metamodelFormat,
				RepresentationFormat modelFormat,
				List<Integer> instances,
				List<Integer> references,
				List<Double> temperatures) {

			this.metamodelName = metamodelName;
			this.llmProvider = llmProvider;
			this.metamodelFormat = metamodelFormat;
			this.modelFormat = modelFormat;
			this.instances = instances;
			this.references = references;
			this.temperatures = temperatures;
			
			// Optional Default values
			printPrompt = true;
			printResponse = false;
			saveResponse = false;
			savePrompt = false;
			saveMetamodel = false;
			saveModel = false;
			printModel = false;
			printRunId = false;
			debug = false;
			numRuns = 1;
			llmModelName = null;
		}

		// =====================================================
		// OPTIONAL SETTERS
		// =====================================================

		public Builder basePath(String value) {
			this.basePath = value;
			return this;
		}

		public Builder outputsFolder(String value) {
			this.outputsFolder = value;
			return this;
		}

		public Builder metamodelsFolder(String value) {
			this.metamodelsFolder = value;
			return this;
		}

		public Builder metamodelExtension(String value) {
			this.metamodelExtension = value;
			return this;
		}

		public Builder modelExtension(String value) {
			this.modelExtension = value;
			return this;
		}

		public Builder printPrompt(boolean value) {
			this.printPrompt = value;
			return this;
		}

		public Builder printResponse(boolean value) {
			this.printResponse = value;
			return this;
		}

		/** Saves the raw response as {run ID}-response.txt in the folder of the run when enabled; defaults to false. */
		public Builder saveResponse(boolean value) {
			this.saveResponse = value;
			return this;
		}

		/** Saves the prompt sent to the LLM as {run ID}-prompt.txt in the folder of the run when enabled; defaults to false. */
		public Builder savePrompt(boolean value) {
			this.savePrompt = value;
			return this;
		}

		public Builder saveMetamodel(boolean value) {
			this.saveMetamodel = value;
			return this;
		}
		
		public Builder saveModel(boolean value) {
			this.saveModel = value;
			return this;
		}

		public Builder printModel(boolean value) {
			this.printModel = value;
			return this;
		}

		/** Whether to print the run ID before each run; defaults to false. */
		public Builder printRunId(boolean value) {
			this.printRunId = value;
			return this;
		}

		public Builder debug(boolean value) {
			this.debug = value;
			return this;
		}

		public Builder llmModelName(String value) {
			this.llmModelName = value;
			return this;
		}

		/** Whether the LLM reasons before answering; null leaves the default of the provider. */
		public Builder reasoning(Boolean value) {
			this.reasoning = value;
			return this;
		}
		
		public Builder numRuns(int value) {
			this.numRuns = value;
			return this;
		}

		// =====================================================
		// BUILD
		// =====================================================

		public ExperimentConfig build() {
			return new ExperimentConfig(this);
		}
	}

	// =========================================================
	// GETTERS
	// =========================================================

	public String getMetamodelName() {
		return metamodelName;
	}

	public LLMProvider getLlmProvider() {
		return llmProvider;
	}

	public String getBasePath() {
		return basePath;
	}

	public String getOutputsFolder() {
		return outputsFolder;
	}

	public String getMetamodelsFolder() {
		return metamodelsFolder;
	}

	public String getMetamodelExtension() {
		return metamodelExtension;
	}

	public String getModelExtension() {
		return modelExtension;
	}

	public boolean isPrintPrompt() {
		return printPrompt;
	}

	public boolean isPrintResponse() {
		return printResponse;
	}

	public boolean isSaveResponse() {
		return saveResponse;
	}

	public boolean isSavePrompt() {
		return savePrompt;
	}

	public boolean isSaveModel() {
		return saveModel;
	}

	public boolean isPrintModel() {
		return printModel;
	}

	public boolean isPrintRunId() {
		return printRunId;
	}

	public int getNumRuns() {
		return numRuns;
	}

	public RepresentationFormat getMetamodelFormat() {
		return metamodelFormat;
	}

	public RepresentationFormat getModelFormat() {
		return modelFormat;
	}

	public List<Integer> getInstances() {
		return instances;
	}

	public List<Integer> getReferences() {
		return references;
	}

	public List<Double> getTemperatures() {
		return temperatures;
	}

	public String getLLMModelName() {
		return llmModelName;
	}

	public Boolean getReasoning() {
		return reasoning;
	}

	/** The model as the results show it, which tells apart its runs with and without reasoning. */
	public String getLLMModelLabel() {
		return modelLabel(llmModelName, reasoning);
	}

	/** The name of a model, followed by -reasoning if it was asked to reason. */
	public static String modelLabel(String modelName, Boolean reasoning) {
		return Boolean.TRUE.equals(reasoning) ? modelName + "-reasoning" : modelName;
	}
	
	public boolean isSaveMetamodel() {
		return saveMetamodel;
	}

	public boolean isDebug() {
		return debug;
	}
}
