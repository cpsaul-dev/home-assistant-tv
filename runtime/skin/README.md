# Casa nórdica para Google TV

Tema claro y oscuro y panel inicial de Home Assistant sin dependencias de HACS.
El panel empieza vacío de dispositivos para poder instalarlo en cualquier casa.

1. Copia `casa-nordica.yaml` a `/config/themes/` y `casa-tv.yaml` a `/config/`.
2. Integra este bloque en tu `configuration.yaml`. Si ya tienes `frontend`,
   `themes` o `lovelace`, incorpora las claves dentro de los bloques existentes.

```yaml
frontend:
  themes: !include_dir_merge_named themes

lovelace:
  dashboards:
    casa-tv:
      mode: yaml
      title: Casa TV
      icon: mdi:television-ambient-light
      show_in_sidebar: true
      filename: casa-tv.yaml
```

3. Comprueba la configuración de Home Assistant y reinicia. Abre **Casa TV**
   desde la barra lateral o accede a `/casa-tv/casa`.
4. Sustituye las tarjetas de texto en `casa-tv.yaml` por tarjetas nativas
   `tile` con los IDs de tus entidades. Guarda la vista de seguridad para
   consultar sensores. La operación diaria con mando usa el cliente nativo.
