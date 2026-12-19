/** Config frontend (prod) : API sur la même origine, chemin relatif. */
export const environment = {
  production: true,
  apiUrl: '/api',
  /** Renseigner une clé MapTiler en prod si OpenFreeMap ne convient pas. */
  mapTilerApiKey: '',
};
