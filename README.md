# Studying the Impact of Input and Output Formats for LLM-Based Model Generation

This repository contains the infrastructure used to run the experiments of the paper: it serialises an EMF
metamodel in a chosen input format, prompts an LLM to generate a model in a chosen output
format, extracts the answer as an EMF model, and validates it against the metamodel and
the requested task.

The raw results and generated models of the paper are available in the replication package
on Zenodo: <https://doi.org/10.5281/zenodo.25098989>.

## Repository structure

| Project | Description |
|---|---|
| [`es.uam.llm.connector`](es.uam.llm.connector) | Unified client for the LLM providers (OpenAI, DeepSeek, Gemini, Claude, Mistral), built on langchain4j. |
| [`es.uam.llm2model.pipeline`](es.uam.llm2model.pipeline) | The generation pipeline. It holds the formatters (metamodel → text), the prompt generator, the extractors and validators of each format (text → EMF model), the model validation rules and the experiment runner (`es.uam.llm2model.Main`). |
| [`es.uam.llm2model.web`](es.uam.llm2model.web) | A web interface to configure and launch experiment batches and follow their results live. |

## Requirements

* Java 21 or later
* Maven 3.9 or later
* API keys of the LLM providers to use

## Running the experiments

### 1. Configure the API keys

The LLM connector reads the API keys from
`es.uam.llm.connector/src/main/resources/config.properties`. The repository includes an
example without keys, [`config.properties.example`](es.uam.llm.connector/src/main/resources/config.properties.example).
Copy it and write the keys of the providers you want to use:

```bash
cp es.uam.llm.connector/src/main/resources/config.properties.example \
   es.uam.llm.connector/src/main/resources/config.properties
```

The file has one key per provider (OpenAI, DeepSeek, Gemini, Claude and Mistral):

```properties
deepseek.api.key=YOUR_DEEPSEEK_API_KEY
```

Only the providers you use need a real key.

### 2. Build the projects

Install the connector and the pipeline in the local Maven repository (in this order,
from the root of the repository):

```bash
mvn -f es.uam.llm.connector install
mvn -f es.uam.llm2model.pipeline install
```

Run the connector install again after changing `config.properties`, as the file is
packaged in its jar.

### 3. Launch the web server

```bash
cd es.uam.llm2model.web
mvn compile exec:java
```

The server listens on port 8080. To use another port or output folder:

```bash
mvn compile exec:java -Dexec.args="8081 --outputs my-outputs"
```

### 4. Launch the experiments

Open <http://localhost:8080/> in a browser (or the port given at launch). Choose the LLMs, metamodels, format combinations, model sizes and number of runs, and press *Run experiments*.
As the runs finish, a table below the form shows the results of each run, and further down
the charts of the results are updated.

> **Warning:** the LLM calls can run in parallel, one per combination of the marked loops.
> This sends many calls to the LLM providers at once, so the cost builds up much faster.
> With no loop marked, the calls run one at a time.

Results are written under `es.uam.llm2model.web/outputs/` (or the folder given with
`--outputs`): one folder per batch, named after
its start date and time, with a `results.csv` file and the prompt, answer and generated model
of every run. An interrupted batch can be resumed with *Continue last batch*.

## Tests

```bash
mvn -f es.uam.llm.connector test
mvn -f es.uam.llm2model.pipeline test
```
The tests do not call any LLM.

## License

This project is licensed under the [Apache License 2.0](LICENSE).

## Contact

Computer Science Department, Universidad Autónoma de Madrid, Spain.
