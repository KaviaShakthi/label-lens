# Label Lens

### AI-Powered Product Label Analysis

Label Lens is a web application that helps users understand the ingredients and information printed on everyday product labels.

Users can upload a product label image and receive an AI-generated analysis of its ingredients, potential concerns, allergens, and suitability based on their selected audience and preferences.

The goal is to make product information easier to understand and help people make more informed choices.

## Features

- Product Label Analysis: Upload an image of a product label for analysis.
- Ingredient Analysis: Understand the purpose of ingredients and their potential concerns.
- Safety Score: Get an overall score based on the AI-generated analysis.
- Allergen Identification: Identify potential allergens mentioned in the product information.
- Personalized Analysis: Select the intended audience, including adults, children, and elderly people.
- Dietary Preferences: Provide dietary preferences and allergy information for a more relevant analysis.
- Scan History: Store and access previous product analyses.

## Technologies Used

| Area | Technology |
|---|---|
| Frontend | React.js, JavaScript, HTML, CSS |
| Build Tool | Vite |
| Backend | Java, Spring Boot |
| AI Integration | Groq API |
| Database | H2 Database |
| API Communication | REST API |
| Development Tools | VS Code, IntelliJ IDEA, Postman, Git, GitHub |

## How It Works

1. The user uploads an image of a product label.
2. The user selects the intended audience.
3. Dietary preferences and allergy information are provided.
4. The React frontend sends the image and user preferences to the Spring Boot backend.
5. The backend processes the request and communicates with the Groq API.
6. The AI generates a structured analysis of the product.
7. The frontend displays the analysis, including the safety score, ingredients, allergens, and warnings.

## Project Structure

```text
Label-Lens/
│
├── label_lens/
│   ├── public/
│   ├── src/
│   │   ├── Components/
│   │   ├── Pages/
│   │   ├── Services/
│   │   ├── App.jsx
│   │   └── main.jsx
│   ├── package.json
│   └── vite.config.js
│
└── label-lens-backend/
    ├── src/
    │   └── main/
    │       ├── java/
    │       │   └── com/labellens/label_lens_backend/
    │       └── resources/
    │           └── application.properties
    └── pom.xml
```

## Getting Started

### Prerequisites

- Node.js and npm
- Java JDK
- Maven
- Git
- Groq API key

### 1. Clone the Repository

```bash
git clone YOUR_GITHUB_REPOSITORY_URL
cd Label-Lens
```

### 2. Start the Frontend

```bash
cd label_lens
npm install
npm run dev
```

The frontend runs at:

`http://localhost:5173`

### 3. Configure the Backend

Set the following environment variable with your own Groq API key:

```text
GROQ_API_KEY=your_api_key
```

Configure `application.properties` to read the environment variable:

```properties
groq.api.key=${GROQ_API_KEY}
```

Do not store API keys directly in the source code or commit them to GitHub.

### 4. Start the Backend

Navigate to the backend directory:

```bash
cd label-lens-backend
```

Run the application:

**Windows:**

```bash
mvnw.cmd spring-boot:run
```

**Linux/macOS:**

```bash
./mvnw spring-boot:run
```

The backend runs at:

`http://localhost:8080`

## Future Improvements

- Barcode-based product identification.
- Product comparison.
- Improved ingredient information and verification.
- Multilingual product label support.
- More detailed nutritional analysis.
- Deployment for public use.

## Disclaimer

Label Lens is intended for informational purposes only. AI-generated results may not always be accurate and should not be considered medical or nutritional advice. Users should verify ingredient and allergen information directly from product packaging.

## Developer

**Kavia Shakthi S**

BCA Student | Aspiring Software Developer
