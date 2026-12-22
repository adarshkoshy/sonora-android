import React from "react";
import ReactDOM from "react-dom/client";
import App from "./App";
import { SonoraAuthProvider } from "./auth";

ReactDOM.createRoot(document.getElementById("root")!).render(
  <React.StrictMode>
    <SonoraAuthProvider><App /></SonoraAuthProvider>
  </React.StrictMode>,
);
