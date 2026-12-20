import { StrictMode } from "react";
import { createRoot } from "react-dom/client";
import "./index.css";
import App from "./App";
import { Picker } from "./Picker";
import { Overlay } from "./Overlay";

const route = location.hash.split("?")[0];

createRoot(document.getElementById("root")!).render(<StrictMode>{route === "#picker" ? <Picker /> : route === "#overlay" ? <Overlay /> : <App />}</StrictMode>);
