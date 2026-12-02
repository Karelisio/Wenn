import { useState, type FormEvent } from "react";
import { useAuth } from "../context/AuthContext";
import { useMode } from "../context/ModeContext";
import OrbitMark from "../components/OrbitMark";
import { localKeysWithPrefix } from "../lib/localStore";

// Copie d'un espace d'avant la mise à jour (ancienne connexion par e-mail) :
// ses données sont sur le serveur, à récupérer avec le code de récupération.
const hadPreviousSpace = (() => {
  try {
    return localKeysWithPrefix("wenn-duo-cache-").length > 0;
  } catch {
    return false;
  }
})();

/**
 * Appairage Duo (plus de compte ni d'e-mail) : la titulaire crée l'espace sur son
 * téléphone ; les autres appareils le rejoignent avec un code à 6 chiffres
 * (Réglages → Couple lié, ou code de migration).
 */
export default function Login() {
  const { createSpace, joinWithCode, unlinkedMessage } = useAuth();
  const { resetMode } = useMode();
  const [step, setStep] = useState<"choice" | "create" | "join">("choice");
  const [name, setName] = useState("Nos règles");
  const [code, setCode] = useState("");
  const [error, setError] = useState<string | null>(null);
  const [loading, setLoading] = useState(false);

  async function handleSubmit(e: FormEvent) {
    e.preventDefault();
    if (
      step === "create" &&
      hadPreviousSpace &&
      !window.confirm(
        "Tu avais déjà un espace sur ce téléphone : pour retrouver ton historique, utilise plutôt « J'ai un code » avec ton code de récupération. Créer un nouvel espace vide quand même ?"
      )
    ) {
      return;
    }
    setError(null);
    setLoading(true);
    const { error } = step === "create" ? await createSpace(name) : await joinWithCode(code);
    setLoading(false);
    if (error) setError(error);
  }

  function go(next: typeof step) {
    setError(null);
    setStep(next);
  }

  return (
    <div className="center-screen">
      <div className="card" style={{ width: "100%", maxWidth: 380, textAlign: "center", position: "relative" }}>
        <button
          className="btn btn-text"
          onClick={step === "choice" ? resetMode : () => go("choice")}
          style={{ position: "absolute", left: 4, top: 4, padding: "6px 10px" }}
          aria-label="Retour"
        >
          ← Retour
        </button>
        <div style={{ display: "flex", justifyContent: "center", marginBottom: 8 }}>
          <OrbitMark size={56} />
        </div>
        <h1 style={{ margin: "0 0 4px" }}>Wenn</h1>
        <p style={{ color: "var(--md-sys-color-on-surface-variant)", marginTop: 0 }}>Suivi de cycle, à deux.</p>

        {unlinkedMessage && (
          <p role="alert" style={{ color: "var(--md-sys-color-error)", fontSize: 13 }}>
            {unlinkedMessage}
          </p>
        )}

        {step === "choice" && hadPreviousSpace && (
          <p style={{ fontSize: 13, color: "var(--md-sys-color-on-surface-variant)" }}>
            Wenn a changé de serveur : entre le code de récupération qu'on t'a donné (« J'ai un code ») pour retrouver
            tout ton historique.
          </p>
        )}

        {step === "choice" && (
          <div style={{ display: "flex", flexDirection: "column", gap: 12, marginTop: 20 }}>
            <button className="btn btn-primary" onClick={() => go("create")}>
              Je suis la titulaire du cycle
            </button>
            <button className="btn btn-secondary" onClick={() => go("join")}>
              J'ai un code
            </button>
          </div>
        )}

        {step !== "choice" && (
          <form onSubmit={handleSubmit} style={{ display: "flex", flexDirection: "column", gap: 12, marginTop: 20 }}>
            {step === "create" ? (
              <>
                <p style={{ margin: 0, fontSize: 13, color: "var(--md-sys-color-on-surface-variant)" }}>
                  Crée ton espace, puis lie ton/ta partenaire depuis Réglages.
                </p>
                <input className="input" value={name} onChange={(e) => setName(e.target.value)} placeholder="Nom (ex : Nos règles)" />
              </>
            ) : (
              <>
                <p style={{ margin: 0, fontSize: 13, color: "var(--md-sys-color-on-surface-variant)" }}>
                  Code à 6 chiffres : donné par la titulaire (Réglages → Couple lié), par un autre de tes appareils, ou
                  reçu pour récupérer tes données après la mise à jour.
                </p>
                <input
                  className="input"
                  value={code}
                  onChange={(e) => setCode(e.target.value.replace(/\D/g, "").slice(0, 6))}
                  placeholder="123456"
                  inputMode="numeric"
                  autoComplete="one-time-code"
                  style={{ textAlign: "center", fontSize: 22, letterSpacing: 6 }}
                />
              </>
            )}
            {error && <p style={{ color: "var(--md-sys-color-error)", fontSize: 13, margin: 0 }}>{error}</p>}
            <button className="btn btn-primary" type="submit" disabled={loading || (step === "join" && code.length !== 6)}>
              {loading ? "..." : step === "create" ? "Créer mon espace" : "Rejoindre"}
            </button>
          </form>
        )}
      </div>
    </div>
  );
}
