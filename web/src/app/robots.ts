import type { MetadataRoute } from "next";

export default function robots(): MetadataRoute.Robots {
  return {
    rules: {
      userAgent: "*",
      allow: ["/", "/verificar", "/privacidad", "/terminos"],
      disallow: ["/portal", "/login", "/api", "/cambiar-clave", "/recuperar", "/restablecer"],
    },
  };
}
