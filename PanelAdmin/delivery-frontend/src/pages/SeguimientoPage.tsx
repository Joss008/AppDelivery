import { useMemo, useState, type FormEvent } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  ExternalLink,
  LocateFixed,
  MapPin,
  Navigation,
  Plus,
  Radio,
  RefreshCw,
} from 'lucide-react';
import {
  extractApiError,
  getStoredUser,
  pedidosApi,
  repartidoresApi,
  ubicacionesApi,
} from '../api';
import { PageHeader } from '../components/layout/PageHeader';
import {
  Badge,
  Button,
  Input,
  Modal,
  PedidoEstadoBadge,
  RepartidorEstadoBadge,
  Select,
  Table,
  type TableColumn,
} from '../components/ui';
import type {
  PedidoResponse,
  RepartidorResponse,
  UbicacionResponse,
} from '../types';

function formatDateTime(iso: string | null | undefined): string {
  if (!iso) return '—';
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) return iso;
  return new Intl.DateTimeFormat('es-PE', {
    day: '2-digit',
    month: 'short',
    year: 'numeric',
    hour: '2-digit',
    minute: '2-digit',
    second: '2-digit',
  }).format(date);
}

function isPedidoFinalizado(pedido: PedidoResponse): boolean {
  return (
    pedido.estado === 'ENTREGADO' ||
    pedido.estado === 'CANCELADO' ||
    pedido.estado === 'RECHAZADO'
  );
}

interface MapFocusPoint {
  id?: number;
  latitud: number;
  longitud: number;
  titulo: string;
  subtitulo: string;
  fecha?: string | null;
}

export function SeguimientoPage() {
  const queryClient = useQueryClient();
  const user = getStoredUser();
  const isAdmin = user?.rol === 'ADMIN';

  const [selectedPedidoId, setSelectedPedidoId] = useState<string>('');
  const [selectedRepartidorId, setSelectedRepartidorId] = useState<string>('');
  const [focusedPoint, setFocusedPoint] = useState<MapFocusPoint | null>(null);
  const [liveRefresh, setLiveRefresh] = useState<boolean>(true);

  // Modal: Registrar ubicación
  const [createOpen, setCreateOpen] = useState(false);
  const [formPedidoId, setFormPedidoId] = useState('');
  const [formRepartidorId, setFormRepartidorId] = useState('');
  const [latitud, setLatitud] = useState('-12.046374');
  const [longitud, setLongitud] = useState('-77.042793');
  const [geoLoading, setGeoLoading] = useState(false);
  const [createError, setCreateError] = useState<string | null>(null);
  const [createFields, setCreateFields] = useState<Record<string, string>>({});

  const refetchInterval = liveRefresh ? 10_000 : false;

  const pedidosQuery = useQuery({
    queryKey: ['pedidos'],
    queryFn: () => pedidosApi.listar(),
    refetchInterval,
  });

  const repartidoresQuery = useQuery({
    queryKey: ['repartidores'],
    queryFn: () => repartidoresApi.listar(),
    refetchInterval,
  });

  const ubicacionesQuery = useQuery({
    queryKey: [
      'ubicaciones',
      selectedPedidoId || 'all',
      selectedRepartidorId || 'all',
    ],
    queryFn: () => {
      const pId = Number(selectedPedidoId);
      const rId = Number(selectedRepartidorId);
      if (pId && rId) {
        return ubicacionesApi.listarPorRepartidorYPedido(rId, pId);
      }
      if (pId) {
        return ubicacionesApi.listarPorPedido(pId);
      }
      return ubicacionesApi.listar();
    },
    refetchInterval,
  });

  const crearMutation = useMutation({
    mutationFn: ubicacionesApi.crear,
    onSuccess: (created) => {
      void queryClient.invalidateQueries({ queryKey: ['ubicaciones'] });
      void queryClient.invalidateQueries({ queryKey: ['pedidos'] });
      void queryClient.invalidateQueries({ queryKey: ['repartidores'] });
      setFocusedPoint({
        id: created.id,
        latitud: Number(created.latitud),
        longitud: Number(created.longitud),
        titulo: `${created.nombreRepartidor} · Pedido #${created.pedidoId}`,
        subtitulo: `Punto #${created.id}`,
        fecha: created.fechaRegistro,
      });
      setCreateOpen(false);
      setCreateError(null);
      setCreateFields({});
    },
    onError: (err) => {
      const apiErr = extractApiError(err);
      setCreateError(apiErr.message);
      setCreateFields(apiErr.campos ?? {});
    },
  });

  const pedidos = useMemo(() => pedidosQuery.data ?? [], [pedidosQuery.data]);
  const repartidores = useMemo(
    () => repartidoresQuery.data ?? [],
    [repartidoresQuery.data]
  );
  const rawUbicaciones = useMemo(
    () => ubicacionesQuery.data ?? [],
    [ubicacionesQuery.data]
  );

  // Si se filtró solo por repartidor (sin pedido específico), filtramos en cliente
  const ubicaciones = useMemo(() => {
    if (!selectedPedidoId && selectedRepartidorId) {
      const rId = Number(selectedRepartidorId);
      return rawUbicaciones.filter((u) => u.repartidorId === rId);
    }
    return rawUbicaciones;
  }, [rawUbicaciones, selectedPedidoId, selectedRepartidorId]);

  // Pedidos elegibles para registrar seguimiento (no finalizados y con repartidor asignado)
  const pedidosActivos = useMemo(
    () =>
      pedidos.filter(
        (p) => !isPedidoFinalizado(p) && p.repartidorId != null
      ),
    [pedidos]
  );

  // Repartidores elegibles (activos en turno)
  const repartidoresActivos = useMemo(
    () =>
      repartidores.filter(
        (r) => r.estado !== 'INACTIVO' && r.estado !== 'FUERA_DE_TURNO'
      ),
    [repartidores]
  );

  // Repartidores que tienen coordenadas GPS reportadas desde la PWA
  const repartidoresConGps = useMemo(
    () =>
      repartidores.filter(
        (r) => r.ultimaLatitud != null && r.ultimaLongitud != null
      ),
    [repartidores]
  );

  const selectedFormPedido = useMemo(
    () => pedidosActivos.find((p) => String(p.id) === formPedidoId) ?? null,
    [pedidosActivos, formPedidoId]
  );

  const defaultPoint: MapFocusPoint | null = useMemo(() => {
    if (ubicaciones[0]) {
      const u = ubicaciones[0];
      return {
        id: u.id,
        latitud: Number(u.latitud),
        longitud: Number(u.longitud),
        titulo: `${u.nombreRepartidor} · Pedido #${u.pedidoId}`,
        subtitulo: `Registro #${u.id}`,
        fecha: u.fechaRegistro,
      };
    }
    const vivo = repartidoresConGps.find((r) => r.gpsActivo) ?? repartidoresConGps[0];
    if (vivo && vivo.ultimaLatitud != null && vivo.ultimaLongitud != null) {
      return {
        latitud: Number(vivo.ultimaLatitud),
        longitud: Number(vivo.ultimaLongitud),
        titulo: `${vivo.nombre} (GPS PWA)`,
        subtitulo: vivo.gpsActivo ? 'Transmisión en vivo' : 'Última posición conocida',
        fecha: vivo.ultimaUbicacionFecha,
      };
    }
    return null;
  }, [ubicaciones, repartidoresConGps]);

  const activePoint = focusedPoint ?? defaultPoint;

  const syncFormWithPedido = (pedido: PedidoResponse | undefined) => {
    if (!pedido) return;
    if (pedido.repartidorId) {
      setFormRepartidorId(String(pedido.repartidorId));
      const rep = repartidores.find((r) => r.id === pedido.repartidorId);
      if (rep?.ultimaLatitud != null && rep?.ultimaLongitud != null) {
        setLatitud(Number(rep.ultimaLatitud).toFixed(6));
        setLongitud(Number(rep.ultimaLongitud).toFixed(6));
      }
    } else if (repartidoresActivos[0]) {
      const rep = repartidoresActivos[0];
      setFormRepartidorId(String(rep.id));
      if (rep.ultimaLatitud != null && rep.ultimaLongitud != null) {
        setLatitud(Number(rep.ultimaLatitud).toFixed(6));
        setLongitud(Number(rep.ultimaLongitud).toFixed(6));
      }
    } else {
      setFormRepartidorId('');
    }
  };

  const openCreateModal = () => {
    const preferredPedido =
      pedidosActivos.find((p) => String(p.id) === selectedPedidoId) ??
      pedidosActivos.find((p) => p.repartidorId != null) ??
      pedidosActivos[0];

    setFormPedidoId(preferredPedido ? String(preferredPedido.id) : '');
    syncFormWithPedido(preferredPedido);
    setCreateError(null);
    setCreateFields({});
    setCreateOpen(true);
  };

  const handleUseBrowserGeo = () => {
    if (!('geolocation' in navigator)) {
      setCreateError('Tu navegador no soporta geolocalización.');
      return;
    }
    setGeoLoading(true);
    navigator.geolocation.getCurrentPosition(
      (pos) => {
        setLatitud(pos.coords.latitude.toFixed(6));
        setLongitud(pos.coords.longitude.toFixed(6));
        setGeoLoading(false);
      },
      () => {
        setCreateError(
          'No se pudo obtener la ubicación actual del navegador.'
        );
        setGeoLoading(false);
      },
      { enableHighAccuracy: true, timeout: 8000 }
    );
  };

  const handleCreateSubmit = (event: FormEvent) => {
    event.preventDefault();
    setCreateError(null);
    setCreateFields({});

    if (!formPedidoId || !formRepartidorId) {
      setCreateError('Debes seleccionar un pedido activo y un repartidor disponible.');
      return;
    }

    crearMutation.mutate({
      pedidoId: Number(formPedidoId),
      repartidorId: Number(formRepartidorId),
      latitud: Number(latitud),
      longitud: Number(longitud),
    });
  };

  const focusRepartidorGps = (rep: RepartidorResponse) => {
    if (rep.ultimaLatitud == null || rep.ultimaLongitud == null) return;
    setFocusedPoint({
      latitud: Number(rep.ultimaLatitud),
      longitud: Number(rep.ultimaLongitud),
      titulo: `${rep.nombre} (GPS PWA)`,
      subtitulo: rep.gpsActivo ? 'Señal GPS activa' : 'Última coordenada reportada',
      fecha: rep.ultimaUbicacionFecha,
    });
  };

  const columns: TableColumn<UbicacionResponse>[] = [
    {
      key: 'id',
      header: 'ID',
      numeric: true,
      render: (item) => (
        <span className="font-medium text-slate-900">#{item.id}</span>
      ),
    },
    {
      key: 'pedido',
      header: 'Pedido',
      numeric: true,
      render: (item) => <Badge tone="info">Pedido #{item.pedidoId}</Badge>,
    },
    {
      key: 'repartidor',
      header: 'Repartidor',
      render: (item) => (
        <span className="font-medium text-slate-900">
          {item.nombreRepartidor}
        </span>
      ),
    },
    {
      key: 'coordenadas',
      header: 'Latitud / Longitud',
      numeric: true,
      render: (item) => (
        <span className="font-mono text-xs text-slate-700">
          {Number(item.latitud).toFixed(6)}, {Number(item.longitud).toFixed(6)}
        </span>
      ),
    },
    {
      key: 'fecha',
      header: 'Fecha de registro',
      numeric: true,
      render: (item) => (
        <span className="text-xs text-slate-500">
          {formatDateTime(item.fechaRegistro)}
        </span>
      ),
    },
    {
      key: 'acciones',
      header: 'Mapa',
      align: 'right',
      render: (item) => (
        <Button
          size="sm"
          variant={activePoint?.id === item.id ? 'primary' : 'secondary'}
          onClick={() =>
            setFocusedPoint({
              id: item.id,
              latitud: Number(item.latitud),
              longitud: Number(item.longitud),
              titulo: `${item.nombreRepartidor} · Pedido #${item.pedidoId}`,
              subtitulo: `Registro #${item.id}`,
              fecha: item.fechaRegistro,
            })
          }
          leftIcon={<MapPin className="h-3.5 w-3.5" strokeWidth={1.75} />}
        >
          Ver punto
        </Button>
      ),
    },
  ];

  const latNum = activePoint ? Number(activePoint.latitud) : -12.046374;
  const lngNum = activePoint ? Number(activePoint.longitud) : -77.042793;
  const delta = 0.008;
  const osmEmbedUrl = `https://www.openstreetmap.org/export/embed.html?bbox=${
    lngNum - delta
  }%2C${latNum - delta}%2C${lngNum + delta}%2C${
    latNum + delta
  }&layer=mapnik&marker=${latNum}%2C${lngNum}`;
  const osmDirectUrl = `https://www.openstreetmap.org/?mlat=${latNum}&mlon=${lngNum}#map=16/${latNum}/${lngNum}`;

  return (
    <div className="space-y-6">
      <PageHeader
        title="Seguimiento y ubicaciones"
        description={
          isAdmin
            ? 'Supervisa las coordenadas reportadas por los repartidores y el trazado de cada pedido (solo lectura).'
            : 'Monitorea en tiempo real el GPS de tus repartidores desde la PWA y el trazado de ubicaciones por pedido.'
        }
        actions={
          <>
            <Button
              variant={liveRefresh ? 'primary' : 'secondary'}
              onClick={() => setLiveRefresh((prev) => !prev)}
              leftIcon={<Radio className="h-4 w-4" strokeWidth={1.75} />}
            >
              {liveRefresh ? 'En vivo (10s)' : 'Tiempo real pausado'}
            </Button>
            <Button
              variant="secondary"
              onClick={() => {
                void ubicacionesQuery.refetch();
                void repartidoresQuery.refetch();
                void pedidosQuery.refetch();
              }}
              loading={ubicacionesQuery.isFetching || repartidoresQuery.isFetching}
              leftIcon={<RefreshCw className="h-4 w-4" strokeWidth={1.75} />}
            >
              Actualizar
            </Button>
            {!isAdmin && (
              <Button
                variant="primary"
                onClick={openCreateModal}
                leftIcon={<Plus className="h-4 w-4" strokeWidth={2} />}
              >
                Registrar ubicación
              </Button>
            )}
          </>
        }
      />

      {/* Panel de señal GPS en vivo desde la PWA de Repartidores */}
      <section className="rounded-xl border border-slate-200 bg-white p-4 shadow-2xs space-y-3">
        <div className="flex items-center justify-between gap-2">
          <div>
            <h2 className="text-sm font-semibold text-slate-900">
              Señal GPS de repartidores (PWA)
            </h2>
            <p className="text-xs text-slate-500">
              Última posición reportada por cada repartidor desde su dispositivo móvil.
            </p>
          </div>
          <Badge tone={repartidores.some((r) => r.gpsActivo) ? 'success' : 'neutral'}>
            {repartidores.filter((r) => r.gpsActivo).length} con GPS activo
          </Badge>
        </div>

        {repartidores.length === 0 ? (
          <p className="text-xs text-slate-500">
            No hay repartidores registrados en la empresa.
          </p>
        ) : (
          <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-3">
            {repartidores.map((rep) => {
              const hasCoords =
                rep.ultimaLatitud != null && rep.ultimaLongitud != null;
              return (
                <div
                  key={rep.id}
                  className="rounded-xl border border-slate-200 bg-slate-50/60 p-3 flex flex-col justify-between gap-2.5"
                >
                  <div className="flex items-start justify-between gap-2">
                    <div className="min-w-0">
                      <p className="text-xs font-semibold text-slate-900 truncate">
                        {rep.nombre}
                      </p>
                      <p className="text-[11px] text-slate-500">
                        DNI {rep.dni}
                      </p>
                    </div>
                    <div className="flex items-center gap-1.5 shrink-0">
                      <span
                        className={`inline-flex items-center gap-1 rounded-full px-2 py-0.5 text-[11px] font-medium border ${
                          rep.gpsActivo
                            ? 'bg-emerald-50 text-emerald-700 border-emerald-200'
                            : 'bg-slate-100 text-slate-500 border-slate-200'
                        }`}
                      >
                        <Navigation
                          className={`h-3 w-3 ${
                            rep.gpsActivo ? 'text-emerald-600' : 'text-slate-400'
                          }`}
                          strokeWidth={2}
                        />
                        {rep.gpsActivo ? 'GPS Activo' : 'GPS Off'}
                      </span>
                      <RepartidorEstadoBadge estado={rep.estado} />
                    </div>
                  </div>

                  {hasCoords ? (
                    <div className="flex items-center justify-between gap-2 pt-1 border-t border-slate-200/80">
                      <div className="text-[11px] text-slate-600 tabular-nums">
                        <p className="font-mono font-medium text-slate-800">
                          {Number(rep.ultimaLatitud).toFixed(5)},{' '}
                          {Number(rep.ultimaLongitud).toFixed(5)}
                        </p>
                        <p className="text-slate-400">
                          {formatDateTime(rep.ultimaUbicacionFecha)}
                        </p>
                      </div>
                      <Button
                        size="sm"
                        variant="secondary"
                        onClick={() => focusRepartidorGps(rep)}
                        leftIcon={<MapPin className="h-3.5 w-3.5" strokeWidth={1.75} />}
                      >
                        Ver en mapa
                      </Button>
                    </div>
                  ) : (
                    <p className="text-[11px] text-slate-400 pt-1 border-t border-slate-200/80">
                      Sin coordenadas reportadas aún desde la PWA
                    </p>
                  )}
                </div>
              );
            })}
          </div>
        )}
      </section>

      {/* Filtros de consulta */}
      <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
        <Select
          label="Filtrar historial por pedido"
          value={selectedPedidoId}
          onChange={(e) => {
            setSelectedPedidoId(e.target.value);
            setFocusedPoint(null);
          }}
          options={[
            { value: '', label: 'Todos los pedidos' },
            ...pedidos.map((p) => ({
              value: p.id,
              label: `Pedido #${p.id} — ${p.nombreCliente} (${p.estado})${
                p.nombreRepartidor ? ` · ${p.nombreRepartidor}` : ''
              }`,
            })),
          ]}
        />

        <Select
          label="Filtrar historial por repartidor"
          value={selectedRepartidorId}
          onChange={(e) => {
            setSelectedRepartidorId(e.target.value);
            setFocusedPoint(null);
          }}
          options={[
            { value: '', label: 'Todos los repartidores' },
            ...repartidores.map((r) => ({
              value: r.id,
              label: `${r.nombre} — DNI ${r.dni} (${r.estado})`,
            })),
          ]}
        />
      </div>

      {/* Vista de mapa + listado */}
      <div className="grid grid-cols-1 lg:grid-cols-3 gap-6 items-start">
        <div className="lg:col-span-2">
          <Table
            data={ubicaciones}
            columns={columns}
            keyExtractor={(item) => item.id}
            loading={ubicacionesQuery.isLoading}
            emptyTitle="No hay puntos de ruta en este filtro"
            emptyDescription={
              isAdmin
                ? 'Aún no se han reportado puntos de seguimiento para los filtros seleccionados.'
                : 'Cuando el repartidor tenga un pedido activo y transmita GPS desde la PWA (o registres un punto manual), aparecerá aquí.'
            }
            emptyAction={
              !isAdmin && pedidosActivos.length > 0 ? (
                <Button size="sm" variant="primary" onClick={openCreateModal}>
                  Registrar coordenada manual
                </Button>
              ) : undefined
            }
          />
        </div>

        <div className="rounded-xl border border-slate-200 bg-white overflow-hidden shadow-2xs">
          <div className="flex items-center justify-between border-b border-slate-100 px-4 py-3">
            <div>
              <h3 className="text-sm font-semibold text-slate-900">
                Vista OpenStreetMap
              </h3>
              <p className="text-xs text-slate-500 tabular-nums">
                {activePoint
                  ? activePoint.titulo
                  : 'Sin punto seleccionado (Lima por defecto)'}
              </p>
            </div>
            <a
              href={osmDirectUrl}
              target="_blank"
              rel="noreferrer"
              className="inline-flex items-center gap-1 text-xs font-medium text-blue-600 hover:text-blue-700"
            >
              Abrir mapa
              <ExternalLink className="h-3.5 w-3.5" strokeWidth={1.75} />
            </a>
          </div>

          <div className="aspect-[4/3] w-full bg-slate-100">
            <iframe
              title="Mapa de ubicación del repartidor"
              src={osmEmbedUrl}
              className="h-full w-full border-0"
              loading="lazy"
            />
          </div>

          {activePoint && (
            <div className="border-t border-slate-100 px-4 py-3 text-xs text-slate-600 space-y-1 tabular-nums">
              <div className="flex justify-between">
                <span className="text-slate-500">Detalle:</span>
                <span className="font-medium text-slate-800">
                  {activePoint.subtitulo}
                </span>
              </div>
              <div className="flex justify-between">
                <span className="text-slate-500">Coordenadas:</span>
                <span className="font-mono font-medium text-slate-900">
                  {latNum.toFixed(6)}, {lngNum.toFixed(6)}
                </span>
              </div>
              <div className="flex justify-between">
                <span className="text-slate-500">Registrado:</span>
                <span>{formatDateTime(activePoint.fecha)}</span>
              </div>
            </div>
          )}
        </div>
      </div>

      {/* Modal: Registrar nueva ubicación */}
      <Modal
        open={createOpen}
        onClose={() => setCreateOpen(false)}
        title="Registrar ubicación de entrega"
        description="Registra manualmente una coordenada geográfica para un pedido activo."
        footer={
          <>
            <Button variant="secondary" onClick={() => setCreateOpen(false)}>
              Cancelar
            </Button>
            <Button
              type="submit"
              form="form-crear-ubicacion"
              variant="primary"
              loading={crearMutation.isPending}
              disabled={
                pedidosActivos.length === 0 || repartidoresActivos.length === 0
              }
            >
              Guardar ubicación
            </Button>
          </>
        }
      >
        {pedidosActivos.length === 0 ? (
          <div className="rounded-lg border border-amber-200 bg-amber-50 px-3.5 py-3 text-xs text-amber-800">
            No hay pedidos activos en curso. Los pedidos finalizados (Entregado,
            Cancelado o Rechazado) no admiten nuevos registros de seguimiento.
          </div>
        ) : (
          <form
            id="form-crear-ubicacion"
            onSubmit={handleCreateSubmit}
            className="space-y-4"
          >
            <Select
              label="Pedido activo"
              value={formPedidoId}
              onChange={(e) => {
                const val = e.target.value;
                setFormPedidoId(val);
                const found = pedidosActivos.find((p) => String(p.id) === val);
                syncFormWithPedido(found);
              }}
              options={pedidosActivos.map((p) => ({
                value: p.id,
                label: `Pedido #${p.id} — ${p.nombreCliente} (${p.estado})${
                  p.nombreRepartidor
                    ? ` · Asignado a ${p.nombreRepartidor}`
                    : ' · Sin repartidor asignado'
                }`,
              }))}
              placeholder="Selecciona un pedido en curso"
              error={createFields.pedidoId}
              required
            />

            {selectedFormPedido && (
              <div className="flex items-center justify-between rounded-lg border border-slate-200 bg-slate-50 px-3 py-2 text-xs">
                <span className="text-slate-600">
                  Estado actual del pedido:
                </span>
                <PedidoEstadoBadge estado={selectedFormPedido.estado} />
              </div>
            )}

            <Select
              label={
                selectedFormPedido?.repartidorId
                  ? 'Repartidor asignado al pedido'
                  : 'Repartidor (se asignará automáticamente al pedido)'
              }
              value={formRepartidorId}
              disabled={Boolean(selectedFormPedido?.repartidorId)}
              onChange={(e) => {
                const val = e.target.value;
                setFormRepartidorId(val);
                const rep = repartidoresActivos.find((r) => String(r.id) === val);
                if (rep?.ultimaLatitud != null && rep?.ultimaLongitud != null) {
                  setLatitud(Number(rep.ultimaLatitud).toFixed(6));
                  setLongitud(Number(rep.ultimaLongitud).toFixed(6));
                }
              }}
              options={repartidoresActivos.map((r) => ({
                value: r.id,
                label: `${r.nombre} — DNI ${r.dni} (${r.estado})${
                  r.gpsActivo ? ' · GPS activo' : ''
                }`,
              }))}
              placeholder="Selecciona un repartidor activo"
              error={createFields.repartidorId}
              required
            />

            <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
              <Input
                label="Latitud (-90 a 90)"
                type="number"
                step="any"
                value={latitud}
                onChange={(e) => setLatitud(e.target.value)}
                error={createFields.latitud}
                required
              />
              <Input
                label="Longitud (-180 a 180)"
                type="number"
                step="any"
                value={longitud}
                onChange={(e) => setLongitud(e.target.value)}
                error={createFields.longitud}
                required
              />
            </div>

            <div className="flex flex-wrap gap-2">
              <Button
                type="button"
                size="sm"
                variant="secondary"
                loading={geoLoading}
                onClick={handleUseBrowserGeo}
                leftIcon={
                  <LocateFixed className="h-3.5 w-3.5" strokeWidth={1.75} />
                }
              >
                Usar GPS de este navegador
              </Button>
            </div>

            {createError && (
              <div
                role="alert"
                className="rounded-lg border border-rose-200 bg-rose-50 px-3 py-2 text-xs text-rose-700"
              >
                {createError}
              </div>
            )}
          </form>
        )}
      </Modal>
    </div>
  );
}
