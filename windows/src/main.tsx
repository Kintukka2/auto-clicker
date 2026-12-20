import { StrictMode } from "react";
import { createRoot } from "react-dom/client";
import "./index.css";
import App from "./App";
import { Picker } from "./Picker";

const isPicker = location.hash === "#picker";

createRoot(document.getElementById("root")!).render(<StrictMode>{isPicker ? <Picker /> : <App />}</StrictMode>);
