package es.uam.llm2model.experiment.task;

/** A generation task: the requirements of the model that the LLM must generate. */
public interface Task {

	/**
	 * @return the task requirements, as they are written in the prompt
	 */
	String build();
}
