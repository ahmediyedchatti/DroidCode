package com.shadowlord.codeide

import java.io.File

/**
 * What creating a project does. Small starters are written by the app itself, instantly and offline.
 * Framework generators (Vite, Next.js, Angular, Laravel ...) are run in the terminal, where their
 * progress is visible, because they download a lot.
 */
class ProjectPlan(
    /** Path inside the project folder -> file text. */
    val files: Map<String, String> = emptyMap(),
    /** Typed into the terminal. Runs inside the project folder when [inside], otherwise in the folder that will hold it. */
    val command: String? = null,
    val inside: Boolean = false,
    /** Files to open first: the first one that exists. A command may only create them later. */
    val open: List<String> = emptyList(),
) {
    /** True if the app makes the project folder itself. A generator that makes its own folder must not find one. */
    val createsFolder get() = command == null || inside
}

class ProjectTemplate(
    val language: String,
    val name: String,
    val description: String,
    /** Needed to run the project. Generators that use a command need them before the project can be created. */
    val tools: List<Toolchain>,
    /** Big install and first build: slow on a phone. */
    val heavy: Boolean = false,
    /** Label of a tick box such as "TypeScript", or null. */
    val option: String? = null,
    /** A second chip this template is also listed under, such as React for Next.js. */
    val also: String? = null,
    val plan: (name: String, option: Boolean) -> ProjectPlan,
)

object ProjectTemplates {

    const val REACT = "React"
    const val FLUTTER = "Flutter"
    const val JS = "JavaScript / TypeScript"
    const val PY = "Python"
    const val JAVA = "Java"
    const val CS = "C#"
    const val PHP = "PHP"
    const val RUBY = "Ruby"
    const val GO = "Go"
    const val RUST = "Rust"
    const val MORE = "More"

    val LANGUAGES = listOf(REACT, FLUTTER, JS, PY, JAVA, CS, PHP, RUBY, GO, RUST, MORE)

    private val NAME = Regex("[a-z][a-z0-9_-]{0,39}")

    /** Null if [name] can be used for a new project inside [parent], otherwise what is wrong with it. */
    fun checkName(name: String, parent: File): String? = when {
        name.isEmpty() -> "Give the project a name"
        !NAME.matches(name) -> "Use lowercase letters, digits, - and _, starting with a letter"
        File(parent, name).exists() -> "There is already a folder called $name here"
        else -> null
    }

    fun forLanguage(language: String) = ALL.filter { it.language == language || it.also == language }

    private fun readme(name: String, text: String) = "# $name\n\n$text\n"

    private fun single(
        language: String, title: String, description: String, tool: Toolchain,
        file: String, code: String,
    ) = ProjectTemplate(language, title, description, listOf(tool)) { name, _ ->
        ProjectPlan(
            files = mapOf(file to code, "README.md" to readme(name, "Open $file and press Run.")),
            open = listOf(file),
        )
    }

    /** create-vite: React, Vue and Svelte. The tick box picks the TypeScript flavour. */
    private fun vite(title: String, template: String, description: String, js: String, ts: String, also: String? = null) =
        ProjectTemplate(JS, title, description, listOf(Languages.NODE), option = "TypeScript", also = also) { name, typescript ->
            val flavour = if (typescript) "$template-ts" else template
            ProjectPlan(
                command = "npm create --yes vite@latest $name -- --template $flavour --no-interactive",
                open = listOf(if (typescript) ts else js),
            )
        }

    private fun springPackage(name: String) = name.filter { it.isLetterOrDigit() }

    /** A minimal nbformat 4 notebook with a markdown cell and a code cell. */
    private fun notebookJson(title: String): String {
        val safe = title.replace("\\", "\\\\").replace("\"", "\\\"")
        return """{
 "cells": [
  {
   "cell_type": "markdown",
   "metadata": {},
   "source": [
    "# $safe\n",
    "\n",
    "Press **Shift+Enter** to run a cell.\n"
   ]
  },
  {
   "cell_type": "code",
   "execution_count": null,
   "metadata": {},
   "outputs": [],
   "source": [
    "print(\"Hello from Jupyter!\")"
   ]
  }
 ],
 "metadata": {
  "kernelspec": {
   "display_name": "Python 3",
   "language": "python",
   "name": "python3"
  },
  "language_info": {
   "name": "python"
  }
 },
 "nbformat": 4,
 "nbformat_minor": 5
}
"""
    }

    val ALL: List<ProjectTemplate> = listOf(
        // ------------------------------------------------------------ Flutter
        ProjectTemplate(FLUTTER, "Flutter app", "Run main.dart to preview, pubspec.yaml to build an APK.", listOf(Languages.FLUTTER), heavy = true) { name, _ ->
            // Dart package names cannot contain "-".
            ProjectPlan(
                command = "flutter create --platforms=web,android --project-name " + name.replace('-', '_') + " " + name,
                open = listOf("lib/main.dart"),
            )
        },

        // ------------------------------------------------------------ JavaScript / TypeScript
        ProjectTemplate(JS, "Node.js script", "One file, run with Node.", listOf(Languages.NODE), option = "TypeScript") { name, ts ->
            val file = if (ts) "index.ts" else "index.js"
            val code = if (ts) {
                "const language: string = \"TypeScript\";\nconsole.log(\"Hello from \" + language + \"!\");\n"
            } else {
                "console.log(\"Hello from Node.js!\");\n"
            }
            ProjectPlan(files = mapOf(file to code, "README.md" to readme(name, "Open $file and press Run.")), open = listOf(file))
        },
        vite("React", "react", "React with Vite. Quick to start, the usual choice.", "src/App.jsx", "src/App.tsx", also = REACT),
        vite("Vue", "vue", "Vue with Vite.", "src/App.vue", "src/App.vue"),
        vite("Svelte", "svelte", "Svelte with Vite.", "src/App.svelte", "src/App.svelte"),
        ProjectTemplate(JS, "Next.js", "React framework with server rendering.", listOf(Languages.NODE), heavy = true, option = "TypeScript", also = REACT) { name, ts ->
            ProjectPlan(
                command = "npx --yes create-next-app@latest $name --yes --use-npm --disable-git " + (if (ts) "--ts" else "--js"),
                open = listOf("app/page.tsx", "app/page.js", "src/app/page.tsx", "src/app/page.js"),
            )
        },
        ProjectTemplate(JS, "Nuxt", "Vue framework with server rendering.", listOf(Languages.NODE), heavy = true) { name, _ ->
            ProjectPlan(
                command = "npm create --yes nuxt@latest $name -- --template minimal --packageManager npm --no-gitInit --no-modules",
                open = listOf("app/app.vue", "app.vue"),
            )
        },
        ProjectTemplate(JS, "Astro", "Content sites with little JavaScript.", listOf(Languages.NODE)) { name, _ ->
            ProjectPlan(
                command = "npm create --yes astro@latest $name -- --template basics --yes --install --no-git --skip-houston",
                open = listOf("src/pages/index.astro"),
            )
        },
        ProjectTemplate(JS, "Angular", "Google's framework, written in TypeScript.", listOf(Languages.NODE), heavy = true) { name, _ ->
            ProjectPlan(
                command = "NG_CLI_ANALYTICS=false npx --yes @angular/cli@latest new $name --defaults --skip-git " +
                        "--style=css --ssr=false --package-manager=npm --ai-config=none",
                open = listOf("src/app/app.ts", "src/app/app.component.ts"),
            )
        },
        ProjectTemplate(JS, "Express", "A small web server.", listOf(Languages.NODE)) { name, _ ->
            ProjectPlan(
                files = mapOf(
                    "package.json" to "{\n  \"name\": \"$name\",\n  \"version\": \"1.0.0\",\n  \"private\": true,\n" +
                            "  \"scripts\": {\n    \"start\": \"node index.js\"\n  },\n" +
                            "  \"dependencies\": {\n    \"express\": \"^5.1.0\"\n  }\n}\n",
                    "index.js" to "const express = require(\"express\");\n\nconst app = express();\nconst port = 3000;\n\n" +
                            "app.get(\"/\", (req, res) => {\n  res.send(\"Hello from Express!\");\n});\n\n" +
                            "app.listen(port, () => {\n  console.log(\"Listening on http://localhost:\" + port);\n});\n",
                    ".gitignore" to "node_modules\n",
                    "README.md" to readme(name, "Press Run. The first run installs the packages, then the server starts."),
                ),
                open = listOf("index.js"),
            )
        },
        ProjectTemplate(JS, "NestJS", "Structured server framework in TypeScript.", listOf(Languages.NODE)) { name, _ ->
            ProjectPlan(
                command = "npx --yes @nestjs/cli@latest new $name --package-manager npm --skip-git",
                open = listOf("src/main.ts"),
            )
        },

        // ------------------------------------------------------------ Python
        single(PY, "Python script", "One file, run with Python.", Languages.PYTHON, "main.py", "print(\"Hello from Python!\")\n"),
        ProjectTemplate(
            PY, "Jupyter Notebook", "Notebook with a Python kernel. Opens in Jupyter.",
            listOf(Languages.PYTHON, Languages.JUPYTER),
        ) { name, _ ->
            val nb = name + ".ipynb"
            ProjectPlan(
                files = mapOf(
                    nb to notebookJson(name),
                    "README.md" to readme(name, "Open $nb to launch Jupyter, or use the terminal menu → Open Jupyter Notebook."),
                ),
                open = listOf(nb),
            )
        },
        ProjectTemplate(PY, "Flask", "A small web app.", listOf(Languages.VENV)) { name, _ ->
            ProjectPlan(
                files = mapOf(
                    "app.py" to "from flask import Flask\n\napp = Flask(__name__)\n\n\n@app.route(\"/\")\ndef home():\n" +
                            "    return \"Hello from Flask!\"\n\n\nif __name__ == \"__main__\":\n" +
                            "    app.run(host=\"127.0.0.1\", port=5000, debug=True)\n",
                    "requirements.txt" to "flask\n",
                    ".gitignore" to ".venv\n__pycache__\n",
                    "README.md" to readme(name, "Press Run. The first run makes a virtual environment and installs Flask."),
                ),
                open = listOf("app.py"),
            )
        },
        ProjectTemplate(PY, "Django", "Batteries-included web framework.", listOf(Languages.VENV)) { name, _ ->
            ProjectPlan(
                files = mapOf("requirements.txt" to "django\n", ".gitignore" to ".venv\n__pycache__\ndb.sqlite3\n"),
                // The app makes the folder, so the terminal only has to set Python up and let Django write its files.
                command = "python3 -m venv .venv && .venv/bin/pip install -r requirements.txt && " +
                        ".venv/bin/django-admin startproject config . && touch .venv/.ready",
                inside = true,
                open = listOf("manage.py"),
            )
        },
        ProjectTemplate(PY, "FastAPI", "Fast API server with automatic docs.", listOf(Languages.VENV)) { name, _ ->
            ProjectPlan(
                files = mapOf(
                    "main.py" to "import uvicorn\nfrom fastapi import FastAPI\n\napp = FastAPI()\n\n\n@app.get(\"/\")\ndef home():\n" +
                            "    return {\"message\": \"Hello from FastAPI!\"}\n\n\nif __name__ == \"__main__\":\n" +
                            "    uvicorn.run(app, host=\"127.0.0.1\", port=8000)\n",
                    "requirements.txt" to "fastapi\nuvicorn\n",
                    ".gitignore" to ".venv\n__pycache__\n",
                    "README.md" to readme(name, "Press Run, then open /docs for the automatic API page."),
                ),
                open = listOf("main.py"),
            )
        },

        // ------------------------------------------------------------ Java
        single(
            JAVA, "Java program", "One file, run with the JDK.", Languages.JAVA, "Main.java",
            "public class Main {\n    public static void main(String[] args) {\n        System.out.println(\"Hello from Java!\");\n    }\n}\n",
        ),
        ProjectTemplate(JAVA, "Spring Boot", "Web server with Maven.", listOf(Languages.JAVA, Languages.MAVEN), heavy = true) { name, _ ->
            val pkg = springPackage(name)
            val dir = "src/main/java/com/example/$pkg"
            ProjectPlan(
                files = mapOf(
                    "pom.xml" to """
                        <?xml version="1.0" encoding="UTF-8"?>
                        <project xmlns="http://maven.apache.org/POM/4.0.0"
                                 xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
                                 xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd">
                            <modelVersion>4.0.0</modelVersion>
                            <parent>
                                <groupId>org.springframework.boot</groupId>
                                <artifactId>spring-boot-starter-parent</artifactId>
                                <version>3.5.0</version>
                                <relativePath/>
                            </parent>
                            <groupId>com.example</groupId>
                            <artifactId>$name</artifactId>
                            <version>0.0.1-SNAPSHOT</version>
                            <name>$name</name>
                            <properties>
                                <java.version>17</java.version>
                            </properties>
                            <dependencies>
                                <dependency>
                                    <groupId>org.springframework.boot</groupId>
                                    <artifactId>spring-boot-starter-web</artifactId>
                                </dependency>
                            </dependencies>
                            <build>
                                <plugins>
                                    <plugin>
                                        <groupId>org.springframework.boot</groupId>
                                        <artifactId>spring-boot-maven-plugin</artifactId>
                                    </plugin>
                                </plugins>
                            </build>
                        </project>
                    """.trimIndent() + "\n",
                    "$dir/Application.java" to """
                        package com.example.$pkg;

                        import org.springframework.boot.SpringApplication;
                        import org.springframework.boot.autoconfigure.SpringBootApplication;

                        @SpringBootApplication
                        public class Application {
                            public static void main(String[] args) {
                                SpringApplication.run(Application.class, args);
                            }
                        }
                    """.trimIndent() + "\n",
                    "$dir/HelloController.java" to """
                        package com.example.$pkg;

                        import org.springframework.web.bind.annotation.GetMapping;
                        import org.springframework.web.bind.annotation.RestController;

                        @RestController
                        public class HelloController {
                            @GetMapping("/")
                            public String hello() {
                                return "Hello from Spring Boot!";
                            }
                        }
                    """.trimIndent() + "\n",
                    "src/main/resources/application.properties" to "server.port=8080\n",
                    ".gitignore" to "target\n",
                    "README.md" to readme(name, "Press Run. Maven downloads Spring on the first run, which takes a while."),
                ),
                open = listOf("$dir/HelloController.java"),
            )
        },

        // ------------------------------------------------------------ C#
        ProjectTemplate(CS, "Console app", "A program that runs in the terminal.", listOf(Languages.DOTNET)) { name, _ ->
            ProjectPlan(command = "dotnet new console -n $name -o $name", open = listOf("Program.cs"))
        },
        ProjectTemplate(CS, "ASP.NET Core", "A minimal web server.", listOf(Languages.ASPNET)) { name, _ ->
            ProjectPlan(command = "dotnet new web -n $name -o $name", open = listOf("Program.cs"))
        },
        ProjectTemplate(CS, "Blazor", "Web UI written in C# and Razor.", listOf(Languages.ASPNET), heavy = true) { name, _ ->
            ProjectPlan(
                command = "dotnet new blazor -n $name -o $name",
                open = listOf("Components/Pages/Home.razor", "Program.cs"),
            )
        },

        // ------------------------------------------------------------ PHP
        single(
            PHP, "PHP script", "One file, run with PHP.", Languages.PHP, "index.php",
            "<?php\n\necho \"Hello from PHP!\\n\";\n",
        ),
        ProjectTemplate(PHP, "Laravel", "Full-featured web framework.", listOf(Languages.PHP, Languages.COMPOSER), heavy = true) { name, _ ->
            ProjectPlan(
                command = "composer create-project --no-interaction laravel/laravel $name",
                open = listOf("routes/web.php"),
            )
        },
        ProjectTemplate(PHP, "Symfony", "Component-based web framework.", listOf(Languages.PHP, Languages.COMPOSER)) { name, _ ->
            ProjectPlan(
                command = "composer create-project --no-interaction symfony/skeleton $name",
                open = listOf("config/routes.yaml", "src/Kernel.php"),
            )
        },

        // ------------------------------------------------------------ Ruby
        single(RUBY, "Ruby script", "One file, run with Ruby.", Languages.RUBY, "main.rb", "puts \"Hello from Ruby!\"\n"),
        ProjectTemplate(RUBY, "Rails", "The Ruby web framework.", listOf(Languages.RUBY, Languages.RAILS), heavy = true) { name, _ ->
            ProjectPlan(command = "rails new $name --skip-git", open = listOf("config/routes.rb"))
        },

        // ------------------------------------------------------------ Go
        ProjectTemplate(GO, "Go program", "One file, run with Go.", listOf(Languages.GO)) { name, _ ->
            ProjectPlan(
                files = mapOf(
                    "main.go" to "package main\n\nimport \"fmt\"\n\nfunc main() {\n\tfmt.Println(\"Hello from Go!\")\n}\n",
                    "README.md" to readme(name, "Open main.go and press Run."),
                ),
                command = "go mod init $name",
                inside = true,
                open = listOf("main.go"),
            )
        },
        ProjectTemplate(GO, "Gin", "Fast web framework.", listOf(Languages.GO)) { name, _ ->
            ProjectPlan(
                files = mapOf(
                    "main.go" to "package main\n\nimport \"github.com/gin-gonic/gin\"\n\nfunc main() {\n" +
                            "\tr := gin.Default()\n\tr.GET(\"/\", func(c *gin.Context) {\n\t\tc.String(200, \"Hello from Gin!\")\n\t})\n" +
                            "\tr.Run(\"127.0.0.1:8080\")\n}\n",
                    ".gitignore" to "$name\n",
                ),
                command = "go mod init $name && go mod tidy",
                inside = true,
                open = listOf("main.go"),
            )
        },
        ProjectTemplate(GO, "Fiber", "Express-style web framework.", listOf(Languages.GO)) { name, _ ->
            ProjectPlan(
                files = mapOf(
                    "main.go" to "package main\n\nimport \"github.com/gofiber/fiber/v2\"\n\nfunc main() {\n" +
                            "\tapp := fiber.New()\n\tapp.Get(\"/\", func(c *fiber.Ctx) error {\n\t\treturn c.SendString(\"Hello from Fiber!\")\n\t})\n" +
                            "\tapp.Listen(\"127.0.0.1:3000\")\n}\n",
                    ".gitignore" to "$name\n",
                ),
                command = "go mod init $name && go mod tidy",
                inside = true,
                open = listOf("main.go"),
            )
        },

        // ------------------------------------------------------------ Rust
        ProjectTemplate(RUST, "Rust program", "A Cargo project.", listOf(Languages.RUST)) { name, _ ->
            ProjectPlan(
                files = cargo(name, "", "fn main() {\n    println!(\"Hello from Rust!\");\n}\n"),
                open = listOf("src/main.rs"),
            )
        },
        ProjectTemplate(RUST, "Axum", "Web framework from the Tokio team.", listOf(Languages.RUST)) { name, _ ->
            ProjectPlan(
                files = cargo(
                    name,
                    "axum = \"0.8\"\ntokio = { version = \"1\", features = [\"full\"] }\n",
                    "use axum::{routing::get, Router};\n\n#[tokio::main]\nasync fn main() {\n" +
                            "    let app = Router::new().route(\"/\", get(|| async { \"Hello from Axum!\" }));\n" +
                            "    let listener = tokio::net::TcpListener::bind(\"127.0.0.1:3000\").await.unwrap();\n" +
                            "    println!(\"Listening on http://{}\", listener.local_addr().unwrap());\n" +
                            "    axum::serve(listener, app).await.unwrap();\n}\n",
                ),
                open = listOf("src/main.rs"),
            )
        },
        ProjectTemplate(RUST, "Actix Web", "Fast, mature web framework.", listOf(Languages.RUST)) { name, _ ->
            ProjectPlan(
                files = cargo(
                    name,
                    "actix-web = \"4\"\n",
                    "use actix_web::{get, App, HttpResponse, HttpServer, Responder};\n\n#[get(\"/\")]\nasync fn index() -> impl Responder {\n" +
                            "    HttpResponse::Ok().body(\"Hello from Actix!\")\n}\n\n#[actix_web::main]\nasync fn main() -> std::io::Result<()> {\n" +
                            "    println!(\"Listening on http://127.0.0.1:8080\");\n" +
                            "    HttpServer::new(|| App::new().service(index))\n        .bind((\"127.0.0.1\", 8080))?\n        .run()\n        .await\n}\n",
                ),
                open = listOf("src/main.rs"),
            )
        },

        // ------------------------------------------------------------ More
        single(
            MORE, "C program", "One file, built with gcc.", Languages.CC, "main.c",
            "#include <stdio.h>\n\nint main(void) {\n    printf(\"Hello from C!\\n\");\n    return 0;\n}\n",
        ),
        single(
            MORE, "C++ program", "One file, built with g++.", Languages.CC, "main.cpp",
            "#include <iostream>\n\nint main() {\n    std::cout << \"Hello from C++!\" << std::endl;\n    return 0;\n}\n",
        ),
        single(MORE, "Dart program", "One file, run with Dart.", Languages.DART, "main.dart", "void main() {\n  print('Hello from Dart!');\n}\n"),
        single(MORE, "Lua script", "One file, run with Lua.", Languages.LUA, "main.lua", "print(\"Hello from Lua!\")\n"),
    )

    private fun cargo(name: String, dependencies: String, main: String) = mapOf(
        "Cargo.toml" to "[package]\nname = \"$name\"\nversion = \"0.1.0\"\nedition = \"2021\"\n\n[dependencies]\n$dependencies",
        "src/main.rs" to main,
        ".gitignore" to "target\n",
        "README.md" to readme(name, "Press Run. The first build downloads and compiles everything, which takes a while on a phone."),
    )
}