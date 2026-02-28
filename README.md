# Java POM Agent 🚀

**Java POM Agent** is an intelligent, AI-powered assistant designed to automate the painful process of upgrading Spring Boot applications. It manages the entire lifecycle of a dependency upgrade—from cloning repository to creating a Pull Request—with a human-in-the-loop workflow.

## 🌟 Key Features

*   ** automated Dependency Upgrades**: Analyzes your `pom.xml` and upgrades Spring Boot parent version and dependencies to the latest stable releases.
*   **🧠 AI-Powered Auto-Fix**: If the build fails after an upgrade, the agent uses GenAI (OpenAI) to analyze build logs, identify errors, and apply code fixes automatically.
*   **🛡️ Vulnerability Remediation**: Proactively attempts to fix known vulnerabilities by updating dependencies.
*   **📍 Context-Aware RAG**: Uses Retrieval-Augmented Generation (RAG) to understand your specific project context (Java files, configs) for better decision making.
*   **✅ Human-in-the-Loop**: pauses after verification to let you review the status before touching your Git repository.
*   **📦 GitHub Integration**: Automatically creates a new branch and opens a comprehensive Pull Request.

---

## 🛠️ How It Works (Step-by-Step)

The agent follows a rigorous 6-step workflow to ensure quality upgrades:

1.  **Clone & Index** 📥
    *   You provide a GitHub URL.
    *   The agent clones the repository to a secure local sandbox.
    *   It indexes your code into a local Vector Store (RAG) to understand your project structure.

2.  **Maven Analysis** 🔍
    *   It scans your `pom.xml`.
    *   Updates the Spring Boot Parent version (e.g., to `3.2.5`).
    *   Updates managed dependencies to their latest releases.

3.  **Build & Verification** 🏗️
    *   It runs `mvn clean install -DskipTests` to verify compilation.
    *   **Auto-Fix Loop**: If the build fails:
        1.  The agent captures the error log.
        2.  It sends the log + relevant file context to the AI Model.
        3.  The AI generates a patch.
        4.  The agent applies the patch and retries the build (up to 3 times).

4.  **Status Reporting** 📊
    *   The UI displays real-time logs of the process.
    *   Once the build passes, the project enters a **"READY_FOR_PR"** state.

5.  **Manual Approval** 👮
    *   The agent pauses and waits for your confirmation.
    *   You click the **"Accept & Create PR"** button in the UI.

6.  **Pull Request** 🚀
    *   The agent pushes the changes to a new branch (e.g., `update-dependencies-<timestamp>`).
    *   It calls the GitHub API to open a Pull Request with a detailed summary of changes.

---

## 🚦 Getting Started

### Prerequisites

*   **Java 17+** installed.
*   **Maven 3.8+** installed.
*   **Node.js 18+** (for Frontend).
*   **OpenAI API Key** (for AI features).
*   **GitHub Personal Access Token** (for creating PRs).

### Installation & Run

1.  **Clone this repository**:
    ```bash
    git clone https://github.com/virendra/java-pom-agent.git
    cd java-pom-agent
    ```

2.  **Set Environment Variables**:
    You need to export your keys for the agent to function.
    ```bash
    export OPENAI_API_KEY=sk-proj-your-openai-key
    export GITHUB_TOKEN=ghp_your-github-token-with-repo-scope
    ```

3.  **Start the Application**:
    We provide a helper script to start both Backend (Spring Boot) and Frontend (React).
    ```bash
    ./start-dev.sh
    ```
    *   Backend runs on: `http://localhost:8081`
    *   Frontend runs on: `http://localhost:5173`

4.  **Access the Dashboard**:
    Open your browser to [http://localhost:5173](http://localhost:5173).

---

## 🏗️ Technology Stack

*   **Backend**: Spring Boot 3.2.5, Spring AI, Spring Data JPA, H2 Database, JGit, Maven Invoker.
*   **Frontend**: React, Vite, React Bootstrap, Axios, Lucide Icons.
*   **AI/LLM**: OpenAI GPT-4o (via Spring AI).
*   **Vector Querying**: SimpleVectorStore (In-memory RAG).

---

## 📝 License
This project is licensed under the MIT License.
