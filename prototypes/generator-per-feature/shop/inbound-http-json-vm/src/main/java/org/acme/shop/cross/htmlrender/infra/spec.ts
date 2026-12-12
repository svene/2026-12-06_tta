import type { paths } from "../generated/types/api";

type Method = "get" | "post" | "put" | "patch" | "delete";
type Op<P extends keyof paths, M extends Method> = NonNullable<paths[P][M]>;
type Ops = { [P in keyof paths]: { [M in Method]: NonNullable<paths[P][M]> }[Method] }[keyof paths];

/** Action URLs: the path must have an operation for this verb, and its path parameters are required. */
type PathFor<M extends Method> = { [P in keyof paths]: paths[P][M] extends undefined ? never : P }[keyof paths];
type PathArgs<P extends keyof paths, M extends Method> =
  Op<P, M> extends { parameters: { path: infer X } } ? ([X] extends [undefined] ? [] : [params: X]) : [];
const fill = (path: string, params?: Record<string, string | number>) =>
  params ? path.replace(/\{(\w+)\}/g, (_, k) => encodeURIComponent(String(params[k]))) : path;
const verb = <M extends Method>() => <P extends PathFor<M> & string>(path: P, ...a: PathArgs<P, M>) =>
  fill(path, a[0] as Record<string, string | number> | undefined);
export const action = { post: verb<"post">(), put: verb<"put">(), patch: verb<"patch">(), delete: verb<"delete">() };

/** The form fields an Action reads. */
type FormOf<P extends keyof paths, M extends Method> =
  Op<P, M> extends { requestBody?: { content: { "application/x-www-form-urlencoded": infer F } } } ? F : never;
export const field = <M extends Method, P extends PathFor<M> & string>(_m: M, _p: P, name: keyof FormOf<P, M> & string) => name;

/** Route names and view models, from the `route` consts of the envelopes. */
type Ok<O> = O extends { responses: { 200: { content: { "application/json": infer E } } } } ? E : never;
export type Envelope = Extract<Ok<Ops>, { route: string }>;
export type UiRouteName = Envelope["route"];
export type VmOf<R extends UiRouteName> = Extract<Envelope, { route: R }>["vm"];

/** Component-route URLs, with the route's query parameters typed. */
type QueryOf<R extends string> = `/uiroute/${R}` extends keyof paths
  ? Op<`/uiroute/${R}`, "get"> extends { parameters: { query?: infer Q } } ? Q : undefined
  : undefined;
export const nameUrl = <R extends UiRouteName>(route: R, ...q: [QueryOf<R>] extends [undefined] ? [] : [query: NonNullable<QueryOf<R>>]) =>
  `/uiroute/${route}` + (q[0] ? "?" + new URLSearchParams(q[0] as Record<string, string>) : "");

/** A header's enum, required or optional; unknown is what the headers' index signature gives when it is absent. */
type Present<T> = unknown extends T ? never : Exclude<T, undefined>;

/** Event names, from the HX-Trigger header enums. */
type Trig<O> = O extends { responses: infer R }
  ? { [S in keyof R]: R[S] extends { headers: { "HX-Trigger"?: infer T } } ? Present<T> : never }[keyof R] : never;
export type UiEventName = Trig<Ops>;
export const eventName = <E extends UiEventName>(e: E) => e;
