# Cornucopia Wear Plus 1.3

Copia independiente de Cornucopia. El módulo `reloj` conserva el mismo identificador y firma para permitir la comunicación con el teléfono existente. El APK es una actualización del reloj, no una segunda app instalable en paralelo. Los motores `FormulaEngine`, `Ean13Codec`, `Code128Codec`, `DirectLabels` y `LabelRenderer` se conservan.

- En cada sección T, **+ NUEVO PRODUCTO** abre el formulario. Todos los campos son obligatorios excepto el nombre al imprimir sin guardar.
- El micrófono del teclado acepta el dictado dígito por dígito, "doble/triple cero" y punto/coma decimal. No rellena ni recorta transcripciones; confirma el resultado con OK.
- Toca el valor para seleccionar y corregir un dígito. También puedes usar el teclado habitual.
- **DICTAR CAMPOS** abre consecutivamente cada campo; confirma cada uno.
- **SOLO IMPRIMIR** abre la confirmación de impresión con un producto temporal. **GUARDAR EN RELOJ** persiste el registro local y permite imprimir, editar y eliminarlo más tarde.
- Los manuales se guardan exclusivamente en el reloj y sobreviven a la sincronización del catálogo. No se envían al teléfono como productos nuevos. Para estos registros, se requiere impresión directa mediante la impresora NIIMBOT configurada; no hay reintento automático por teléfono. La última impresión local puede repetirse directamente.
- El reconocimiento usa el servicio de voz instalado en Wear OS, con alternativa de entrada del sistema y teclado manual. El modo sin conexión depende del servicio.

Pruebas automatizadas: `DictadoNumericoTest` y `ProductosManualesTest`. El flujo de voz real se debe verificar en el Galaxy Watch 6.
