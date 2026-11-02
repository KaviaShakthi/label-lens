import { useState } from "react";

import Home from "./Pages/Home";
import Scanner from "./Pages/Scanner";
import Results from "./Pages/Results";
import Settings from "./Pages/Settings";

import Navbar from "./Components/Navbar";

function App() {
  const [screen, setScreen] = useState("home");

  const [image, setImage] = useState(null);
  const [results, setResults] = useState(null);
  async function testBackend() {
  try {
    const response = await fetch("http://localhost:8080/api/test");

    const data = await response.text();

    alert(data);
  } catch (error) {
    console.error(error);
    alert("Could not connect to backend.");
  }
}

  return (
    <div className="app">
      <button onClick={testBackend}>
  Test Backend Connection
</button>
      <Navbar setScreen={setScreen} />

      {screen === "home" && (
        <Home setScreen={setScreen} />
      )}

      {screen === "scanner" && (
        <Scanner
          setScreen={setScreen}
          setImage={setImage}
          setResults={setResults}
        />
      )}

      {screen === "results" && (
        <Results
          results={results}
          image={image}
          setScreen={setScreen}
        />
      )}

      {screen === "settings" && (
        <Settings setScreen={setScreen} />
      )}
    </div>
  );
}

export default App;