/** The Message catalogs, which bundle.mjs merges and checks. Every catalog is complete: Message code -> message. */
declare module "virtual:i18n" {
	export const english: Record<string, string>;
	/** The other languages: BCP 47 tag -> the URL of the catalog. */
	export const manifest: Record<string, string>;
}
