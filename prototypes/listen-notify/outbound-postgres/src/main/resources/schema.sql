-- Run once when the database is created: Dev Services (init-script-path) and the replica checks (initdb.d).
create table shop_table (number int primary key, seats int not null, guest text, persons int not null default 0);
insert into shop_table (number, seats) values (1, 2), (2, 2), (3, 4), (4, 4), (5, 6);
create table booking (id bigint generated always as identity primary key, name text not null, persons int not null,
    status text not null, table_number int, requested_at timestamptz not null, decided_at timestamptz, ended_at timestamptz);
create table placed_order (id bigint generated always as identity primary key, table_number int not null,
    item text not null, quantity int not null, status text not null, placed_at timestamptz not null);
