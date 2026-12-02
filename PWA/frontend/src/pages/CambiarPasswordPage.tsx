import { useState, type FormEvent } from 'react';
import { useNavigate } from 'react-router-dom';
import { Eye, EyeOff, KeyRound, Lock, LogOut, ShieldAlert } from 'lucide-react';
import { extractApiError } from '../api';
import { Button, Input } from '../components/ui';
import { useAuth } from '../context/AuthContext';

export function CambiarPasswordPage() {
  const navigate = useNavigate();
  const { driver, changePassword, logout } = useAuth();

  const [passwordActual, setPasswordActual] = useState('');
  const [passwordNueva, setPasswordNueva] = useState('');
  const [confirmarPassword, setConfirmarPassword] = useState('');
  const [showActual, setShowActual] = useState(false);
  const [showNueva, setShowNueva] = useState(false);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({});

  const handleSubmit = async (event: FormEvent) => {
    event.preventDefault();
    setError(null);
    setFieldErrors({});

    const cleanActual = passwordActual.trim();
    const cleanNueva = passwordNueva.trim();
    const cleanConfirm = confirmarPassword.trim();

    if (!cleanActual) {
      setFieldErrors({ passwordActual: 'Ingresa tu contraseña actual.' });
      return;
    }
    if (cleanNueva.length < 8) {
      setFieldErrors({
        passwordNueva: 'La nueva contraseña debe tener al menos 8 caracteres.',
      });
      return;
    }
    if (driver?.dni && cleanNueva.toLowerCase() === driver.dni.toLowerCase()) {
      setFieldErrors({
        passwordNueva: 'Por seguridad, no puedes usar tu DNI como contraseña.',
      });
      return;
    }
    if (cleanNueva !== cleanConfirm) {
      setFieldErrors({
        confirmarPassword: 'Las contraseñas nuevas no coinciden.',
      });
      return;
    }

    setLoading(true);
    try {
      await changePassword({
        passwordActual: cleanActual,
        passwordNueva: cleanNueva,
      });
      navigate('/inicio', { replace: true });
    } catch (err) {
      const apiErr = extractApiError(err);
      setError(apiErr.message);
      setFieldErrors(apiErr.campos ?? {});
    } finally {
      setLoading(false);
    }
  };

  return (
    <div className="min-h-[100dvh] bg-slate-100/80 flex flex-col items-center justify-center px-4 py-8">
      <div className="w-full max-w-sm space-y-4">
        <div className="flex flex-col items-center text-center">
          <div className="h-13 w-13 rounded-2xl bg-amber-500 text-white flex items-center justify-center shadow-sm mb-3">
            <ShieldAlert className="h-6 w-6" strokeWidth={2} />
          </div>
          <h1 className="text-lg font-bold tracking-tight text-slate-900">
            Actualiza tu contraseña
          </h1>
          <p className="mt-1 text-xs text-slate-600 max-w-[290px]">
            Hola <strong className="font-semibold text-slate-800">{driver?.nombre}</strong>. Por seguridad en tu primer ingreso debes crear una clave personal antes de operar.
          </p>
        </div>

        <div className="rounded-2xl border border-slate-200 bg-white p-5 shadow-xs">
          <form onSubmit={handleSubmit} className="space-y-4" noValidate>
            <Input
              label="Contraseña actual (DNI o clave inicial)"
              type={showActual ? 'text' : 'password'}
              autoComplete="current-password"
              placeholder="Ingresa tu clave actual"
              value={passwordActual}
              onChange={(e) => setPasswordActual(e.target.value)}
              error={fieldErrors.passwordActual}
              leftAdornment={<KeyRound className="h-4 w-4" strokeWidth={1.8} />}
              rightAdornment={
                <button
                  type="button"
                  onClick={() => setShowActual((prev) => !prev)}
                  className="p-1 rounded-md text-slate-400 hover:text-slate-600 cursor-pointer"
                  aria-label={showActual ? 'Ocultar clave' : 'Mostrar clave'}
                >
                  {showActual ? (
                    <EyeOff className="h-4 w-4" strokeWidth={1.8} />
                  ) : (
                    <Eye className="h-4 w-4" strokeWidth={1.8} />
                  )}
                </button>
              }
              required
            />

            <Input
              label="Nueva contraseña personal"
              type={showNueva ? 'text' : 'password'}
              autoComplete="new-password"
              placeholder="Mínimo 8 caracteres (distinta al DNI)"
              value={passwordNueva}
              onChange={(e) => setPasswordNueva(e.target.value)}
              error={fieldErrors.passwordNueva}
              leftAdornment={<Lock className="h-4 w-4" strokeWidth={1.8} />}
              rightAdornment={
                <button
                  type="button"
                  onClick={() => setShowNueva((prev) => !prev)}
                  className="p-1 rounded-md text-slate-400 hover:text-slate-600 cursor-pointer"
                  aria-label={showNueva ? 'Ocultar clave' : 'Mostrar clave'}
                >
                  {showNueva ? (
                    <EyeOff className="h-4 w-4" strokeWidth={1.8} />
                  ) : (
                    <Eye className="h-4 w-4" strokeWidth={1.8} />
                  )}
                </button>
              }
              required
            />

            <Input
              label="Confirmar nueva contraseña"
              type={showNueva ? 'text' : 'password'}
              autoComplete="new-password"
              placeholder="Repite la nueva contraseña"
              value={confirmarPassword}
              onChange={(e) => setConfirmarPassword(e.target.value)}
              error={fieldErrors.confirmarPassword}
              leftAdornment={<Lock className="h-4 w-4" strokeWidth={1.8} />}
              required
            />

            {error && (
              <div
                role="alert"
                className="rounded-xl border border-rose-200 bg-rose-50 px-3.5 py-2.5 text-xs font-medium text-rose-700"
              >
                {error}
              </div>
            )}

            <Button
              type="submit"
              variant="primary"
              size="lg"
              fullWidth
              loading={loading}
            >
              Guardar contraseña e ingresar
            </Button>
          </form>

          <div className="mt-4 pt-3 border-t border-slate-100">
            <Button
              type="button"
              variant="ghost"
              size="sm"
              fullWidth
              leftIcon={<LogOut className="h-4 w-4 text-slate-500" strokeWidth={1.8} />}
              onClick={() => void logout()}
            >
              Cerrar sesión
            </Button>
          </div>
        </div>
      </div>
    </div>
  );
}
